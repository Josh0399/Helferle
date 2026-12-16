package dev.josh.helferle.feature.shopping

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AnalyzeResult
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.NoReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.ParsedReceipt
import dev.josh.helferle.feature.shopping.receipt.ReceiptAnalyzer
import dev.josh.helferle.feature.shopping.receipt.ReceiptLine
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import dev.josh.helferle.feature.shopping.receipt.ReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.TidyInput
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import dev.josh.helferle.feature.shopping.receipt.TidyResult
import dev.josh.helferle.feature.shopping.ui.ImportSummary
import dev.josh.helferle.feature.shopping.ui.ReceiptImportState
import dev.josh.helferle.feature.shopping.ui.ReceiptImportViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

private const val SETTLE_TIMEOUT_MS = 5_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ReceiptImportViewModelTest {
    @BeforeTest
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private var counter = 0
    private val shopping =
        run {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            HelferleDatabase.Schema.create(driver)
            ShoppingUseCases(SqlDelightShoppingRepository(HelferleDatabase(driver)), { "id-${counter++}" }, { 1L })
        }

    private fun receipt(
        day: String,
        total: String,
    ) = listOf("Milch 1,35 A", "Eier 1,99 A", "zu zahlen $total", "$day 11:49")

    private val branch = listOf("Teststr. 1", "70771 Leinfelden-Echterdingen")

    private val files =
        mapOf(
            "a" to receipt("05.10.26", "3,34"),
            "b" to receipt("12.10.26", "3,34"),
            "bad" to listOf("a photo of a cat"),
            "dearer" to listOf("MILCH 1,45 A", "zu zahlen 1,45", "19.10.26 11:49"),
            "off" to listOf("Milch 1,35 A", "zu zahlen 9,99", "26.10.26 11:49"),
            "many" to (1..120).map { "Produkt $it 1,00 A" } + listOf("zu zahlen 120,00", "02.11.26 11:49"),
            "new1" to branch + receipt("05.10.26", "3,34"),
            "new2" to branch + receipt("12.10.26", "3,34"),
        )

    private val released = mutableListOf<String>()

    // A test can hold reading back by putting an open gate here.
    private var gate: CompletableDeferred<Unit>? = null

    private val scanner =
        object : ReceiptScanner {
            override suspend fun loadThumbnail(file: String): ImageBitmap? = null

            override suspend fun loadFull(file: String): List<ImageBitmap> = emptyList()

            override suspend fun loadForUpload(file: String): List<ByteArray> = emptyList()

            override fun release(files: List<String>) {
                released += files
            }

            @Composable
            override fun rememberPicker(onPicked: (List<String>) -> Unit): () -> Unit = { }

            @Composable
            override fun rememberCamera(onTaken: (String?) -> Unit): () -> Unit = { }

            override suspend fun readRows(file: String): List<String> {
                gate?.await()
                return files.getValue(file)
            }
        }

    private fun viewModel(tidier: ReceiptTidier = NoReceiptTidier) =
        ReceiptImportViewModel(scanner, shopping, tidier) { LocalDate(2026, 12, 15) }

    private fun ReceiptImportViewModel.review() = assertIs<ReceiptImportState.Review>(state.value)

    // The database works on real threads, so wait (in real time) until reading, sorting or saving is over.
    private suspend fun ReceiptImportViewModel.settle() =
        withContext(Dispatchers.Default) {
            withTimeout(SETTLE_TIMEOUT_MS) {
                state.first {
                    it !is ReceiptImportState.Reading &&
                        it !is ReceiptImportState.Saving &&
                        !(it is ReceiptImportState.Review && it.sorting)
                }
            }
        }

    /** A tidier that answers with what the test gives it and remembers what it was asked. */
    private class FakeTidier(
        private val answer: (List<TidyInput>) -> TidyResult,
    ) : ReceiptTidier {
        var asked: List<TidyInput> = emptyList()
        var groups: List<String> = emptyList()

        override suspend fun sort(
            lines: List<TidyInput>,
            knownGroups: List<String>,
        ): TidyResult {
            asked = lines
            groups = knownGroups
            return answer(lines)
        }
    }

    @Test
    fun severalFilesAreReviewedOneAfterTheOther() =
        runTest {
            val model = viewModel()

            model.filesPicked(listOf("a", "b"))

            model.settle()

            model.reviewOneByOne()

            model.settle()

            assertEquals(1, model.review().position)
            assertEquals(2, model.review().count)
            assertEquals(LocalDate(2026, 10, 5), model.review().review.boughtOn)
            model.save()
            model.settle()
            assertEquals(2, model.review().position)
            assertEquals(LocalDate(2026, 10, 12), model.review().review.boughtOn)
            model.save()
            model.settle()
            assertEquals(ReceiptImportState.Done(ImportSummary(saved = 2, prices = 4)), model.state.value)
            assertEquals(
                4,
                shopping
                    .observePriceBook()
                    .first()
                    .prices.size,
            )
        }

    private fun ReceiptImportViewModel.batch() = assertIs<ReceiptImportState.Batch>(state.value)

    private suspend fun ReceiptImportViewModel.together(vararg picked: String) {
        filesPicked(picked.toList())
        settle()
        reviewTogether()
        withContext(Dispatchers.Default) {
            withTimeout(SETTLE_TIMEOUT_MS) { state.first { it is ReceiptImportState.Batch && !it.sorting } }
        }
    }

    @Test
    fun severalReceiptsAskHowToReviewThemBeforeAnythingIsSent() =
        runTest {
            val tidier = FakeTidier { TidyResult.Off }
            val model = viewModel(tidier)

            model.filesPicked(listOf("a", "b"))
            model.settle()

            assertEquals(ReceiptImportState.Choose(2), model.state.value)
            assertEquals(emptyList(), tidier.asked)
        }

    @Test
    fun aBatchAsksTheAiAboutEveryProductOnce() =
        runTest {
            val tidier = FakeTidier { TidyResult.Off }
            val model = viewModel(tidier)

            model.together("a", "b", "dearer")

            assertEquals(listOf("Milch", "Eier"), tidier.asked.map { it.name })
        }

    @Test
    fun aDecisionInABatchCountsForEveryReceiptAndKeepsEachPrice() =
        runTest {
            val model =
                viewModel(
                    FakeTidier { TidyResult.Sorted(listOf(TidyProposal(0, LineBucket.TIDY, "Vollmilch", "Milch"))) },
                )
            model.together("a", "dearer")

            model.saveBatch()
            model.settle()

            assertEquals(ReceiptImportState.Done(ImportSummary(saved = 2, prices = 3)), model.state.value)
            val book = shopping.observePriceBook().first()
            val milk = book.products.single { it.name == "Vollmilch" }
            assertEquals(
                setOf(135, 145),
                book.prices
                    .filter { it.productId == milk.id }
                    .map { it.amountCents }
                    .toSet(),
            )
        }

    @Test
    fun aDroppedProductIsSavedFromNoReceiptOfTheBatch() =
        runTest {
            val model = viewModel()
            model.together("a", "b")

            val eggs =
                model
                    .batch()
                    .batch.lines
                    .single { it.line.name == "Eier" }
            model.moveBatchLine(eggs.key, LineBucket.DROP)
            model.saveBatch()
            model.settle()

            assertEquals(ReceiptImportState.Done(ImportSummary(saved = 2, prices = 2)), model.state.value)
        }

    @Test
    fun aReceiptThatDoesNotAddUpIsReviewedOnItsOwnAfterTheBatch() =
        runTest {
            val tidier =
                FakeTidier { TidyResult.Sorted(listOf(TidyProposal(0, LineBucket.TIDY, "Vollmilch", "Milch"))) }
            val model = viewModel(tidier)
            model.together("a", "off")
            tidier.asked = emptyList()

            model.saveBatch()
            model.settle()

            val left = model.review()
            assertEquals(999, left.review.totalCents)
            assertTrue(left.skippable)
            // It comes already sorted, the AI is not asked a second time.
            assertEquals(
                "Vollmilch",
                left.review.lines
                    .single()
                    .savedName,
            )
            assertEquals(emptyList(), tidier.asked)
            model.skip()
            model.settle()
            assertEquals(ReceiptImportState.Done(ImportSummary(saved = 1, prices = 2, skipped = 1)), model.state.value)
        }

    @Test
    fun aNewBranchChosenInABatchIsChosenForItsOtherReceiptsAndCreatedOnce() =
        runTest {
            val model = viewModel()
            model.together("new1", "new2")

            model.useProposedBatchShop(0)
            assertTrue(
                model
                    .batch()
                    .batch.receipts
                    .all { it.review.createProposed },
            )
            model.saveBatch()
            model.settle()

            val shop = shopping.observeShops().first().single()
            assertEquals(
                setOf(shop.id),
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .map { it.shopId }
                    .toSet(),
            )
        }

    @Test
    fun manyProductsAreSentToTheAiInSeveralRequests() =
        runTest {
            val requests = mutableListOf<Int>()
            val model =
                viewModel(
                    FakeTidier { lines ->
                        requests += lines.size
                        TidyResult.Sorted(listOf(TidyProposal(0, LineBucket.DROP)))
                    },
                )

            model.filesPicked(listOf("many"))
            model.settle()

            assertEquals(listOf(50, 50, 20), requests)
            // Index 0 of every request is a different line of the receipt.
            assertEquals(
                listOf("Produkt 1", "Produkt 51", "Produkt 101"),
                model
                    .review()
                    .review.lines
                    .filter { it.bucket == LineBucket.DROP }
                    .map { it.name },
            )
        }

    private suspend fun importOnce(
        file: String,
        tidier: ReceiptTidier = NoReceiptTidier,
        change: ReceiptImportViewModel.() -> Unit = {},
    ) {
        val model = viewModel(tidier)
        model.filesPicked(listOf(file))
        model.settle()
        model.change()
        model.save()
        model.settle()
    }

    @Test
    fun aConfirmedTidyIsAppliedToTheNextReceiptAndNotSentToTheAi() =
        runTest {
            importOnce(
                "a",
                FakeTidier { TidyResult.Sorted(listOf(TidyProposal(0, LineBucket.TIDY, "Vollmilch", "Milch"))) },
            )
            val tidier = FakeTidier { TidyResult.Sorted(listOf(TidyProposal(0, LineBucket.DROP))) }
            val model = viewModel(tidier)

            model.filesPicked(listOf("b"))
            model.settle()

            val lines = model.review().review.lines
            assertEquals("Vollmilch", lines[0].savedName)
            assertTrue(lines[0].remembered)
            assertEquals(listOf("Eier"), tidier.asked.map { it.name })
            // Index 0 of what was sent is the second line of the receipt.
            assertEquals(LineBucket.DROP, lines[1].bucket)
        }

    @Test
    fun aRenamedLineIsRememberedWithAiOff() =
        runTest {
            importOnce("a") { editLine(1, "Eier Freiland", 199, PriceUnit.PIECE) }
            val model = viewModel()

            model.filesPicked(listOf("b"))
            model.settle()

            assertEquals(
                listOf("Milch", "Eier Freiland"),
                model
                    .review()
                    .review.lines
                    .map { it.savedName },
            )
        }

    @Test
    fun aRememberedDropTakenBackIsForgotten() =
        runTest {
            importOnce("a") { moveLine(1, LineBucket.DROP) }
            importOnce("b") {
                assertEquals(LineBucket.DROP, review().review.lines[1].bucket)
                moveLine(1, LineBucket.KEEP)
            }

            assertEquals(emptyMap(), shopping.loadReceiptAliases())
        }

    @Test
    fun nothingIsRememberedFromASkippedReceipt() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a", "b"))
            model.settle()
            model.reviewOneByOne()
            model.settle()

            model.moveLine(1, LineBucket.DROP)
            model.skip()
            model.settle()

            assertEquals(emptyMap(), shopping.loadReceiptAliases())
            assertEquals(
                LineBucket.KEEP,
                model
                    .review()
                    .review.lines[1]
                    .bucket,
            )
        }

    @Test
    fun aBatchAppliesWhatIsRememberedAndOnlyAsksAboutTheRest() =
        runTest {
            importOnce("a") { moveLine(0, LineBucket.DROP) }
            val tidier = FakeTidier { TidyResult.Off }
            val model = viewModel(tidier)

            model.together("a", "b")

            val milk =
                model
                    .batch()
                    .batch.lines
                    .single { it.line.printed == "Milch" }
            assertEquals(LineBucket.DROP, milk.line.bucket)
            assertTrue(milk.line.remembered)
            assertEquals(listOf("Eier"), tidier.asked.map { it.name })
        }

    @Test
    fun everyReceiptKeepsItsOwnPictureAlsoWhenTheBatchSortsThemByDate() =
        runTest {
            val model = viewModel()

            model.together("b", "a")

            assertEquals(
                listOf("a", "b"),
                model
                    .batch()
                    .batch.receipts
                    .map { it.review.image },
            )
        }

    @Test
    fun aReceiptLeftOverFromABatchStillHasItsPicture() =
        runTest {
            val model = viewModel()
            model.together("a", "off")

            model.saveBatch()
            model.settle()

            assertEquals("off", model.review().review.image)
        }

    @Test
    fun picturesAreReleasedWhenTheImportIsOverAndNotBefore() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a", "b"))
            model.settle()
            model.reviewOneByOne()
            model.settle()

            model.save()
            model.settle()
            assertEquals(emptyList(), released)

            model.save()
            model.settle()
            assertEquals(listOf("a", "b"), released)
        }

    @Test
    fun picturesThatCouldNotBeReadAreReleased() =
        runTest {
            val model = viewModel()

            model.filesPicked(listOf("bad"))
            model.settle()

            assertEquals(listOf("bad"), released)
        }

    @Test
    fun cancellingAReviewSavesNothingAndTeachesNothing() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a"))
            model.settle()
            model.moveLine(0, LineBucket.DROP)

            model.cancel()

            assertEquals(ReceiptImportState.Idle, model.state.value)
            assertEquals(listOf("a"), released)
            assertEquals(emptyMap(), shopping.loadReceiptAliases())
            assertTrue(
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .isEmpty(),
            )
        }

    @Test
    fun cancellingABatchSavesNothing() =
        runTest {
            val model = viewModel()
            model.together("a", "b")

            model.cancel()

            assertEquals(ReceiptImportState.Idle, model.state.value)
            assertTrue(
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .isEmpty(),
            )
        }

    @Test
    fun cancellingAfterAReceiptWasSavedShowsWhatWasSaved() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a", "b"))
            model.settle()
            model.reviewOneByOne()
            model.settle()
            model.save()
            model.settle()

            model.cancel()

            assertEquals(ReceiptImportState.Done(ImportSummary(saved = 1, prices = 2)), model.state.value)
        }

    @Test
    fun aReadCancelledHalfwayDoesNotComeBack() =
        runTest {
            val open = CompletableDeferred<Unit>()
            gate = open
            val model = viewModel()
            model.filesPicked(listOf("a"))

            model.cancel()
            open.complete(Unit)
            withContext(Dispatchers.Default) { kotlinx.coroutines.delay(300) }

            assertEquals(ReceiptImportState.Idle, model.state.value)
        }

    private class FakeAnalyzer(
        private val result: AnalyzeResult,
        override val available: Boolean = true,
    ) : ReceiptAnalyzer {
        val asked = mutableListOf<String>()
        val filing = mutableListOf<Boolean>()

        // A test can hold the answers back by putting an open gate here.
        var gate: CompletableDeferred<Unit>? = null

        override suspend fun analyze(
            file: String,
            fileInto: List<String>?,
        ): AnalyzeResult {
            asked += file
            filing += fileInto != null
            gate?.await()
            return result
        }
    }

    private val aiReceipt =
        AnalyzeResult.Read(
            ParsedReceipt(
                boughtOn = LocalDate(2026, 10, 5),
                postalCode = null,
                totalCents = 280,
                lines = listOf(ReceiptLine("KAESE", 1.0, PriceUnit.PIECE, 280, 280)),
                chain = null,
            ),
        )

    private fun viewModel(
        analyzer: ReceiptAnalyzer,
        tidier: ReceiptTidier = NoReceiptTidier,
    ) = ReceiptImportViewModel(scanner, shopping, tidier, analyzer) { LocalDate(2026, 12, 15) }

    private fun filedByAi(vararg names: Pair<String, TidyProposal?>) =
        AnalyzeResult.Read(
            ParsedReceipt(
                boughtOn = LocalDate(2026, 10, 5),
                postalCode = null,
                totalCents = 280 * names.size,
                lines = names.map { ReceiptLine(it.first, 1.0, PriceUnit.PIECE, 280, 280, suggested = it.second) },
                chain = null,
            ),
        )

    private val cheese = TidyProposal(0, LineBucket.TIDY, "Gouda", "Käse", null)

    @Test
    fun aReceiptFiledWhileReadingIsNotSentToTheTidier() =
        runTest {
            val tidier = FakeTidier { TidyResult.Sorted(emptyList()) }
            val model = viewModel(FakeAnalyzer(filedByAi("KAESE" to cheese)), tidier)
            model.setAnalyzeWithAi(true)

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(emptyList(), tidier.asked)
            val line =
                model
                    .review()
                    .review.lines
                    .single()
            assertEquals(LineBucket.TIDY, line.bucket)
            assertEquals("Gouda", line.savedName)
        }

    @Test
    fun onlyLinesTheReaderDidNotFileGoToTheTidier() =
        runTest {
            val tidier = FakeTidier { TidyResult.Sorted(emptyList()) }
            val model = viewModel(FakeAnalyzer(filedByAi("KAESE" to cheese, "BROT" to null)), tidier)
            model.setAnalyzeWithAi(true)

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(listOf("BROT"), tidier.asked.map { it.name })
        }

    @Test
    fun aRememberedNameBeatsTheFilingFromReading() =
        runTest {
            val first = viewModel(FakeAnalyzer(filedByAi("KAESE" to null)))
            first.setAnalyzeWithAi(true)
            first.filesPicked(listOf("a"))
            first.settle()
            first.moveLine(0, LineBucket.TIDY)
            first.editLine(0, "Bergkäse", 280, PriceUnit.PIECE)
            first.save()
            first.settle()

            val second = viewModel(FakeAnalyzer(filedByAi("KAESE" to cheese)))
            second.setAnalyzeWithAi(true)
            second.filesPicked(listOf("b"))
            second.settle()

            val line =
                second
                    .review()
                    .review.lines
                    .single()
            assertTrue(line.remembered)
            assertEquals("Bergkäse", line.savedName)
        }

    @Test
    fun severalReceiptsAreOnlyReadAndThenFiledInOneRequest() =
        runTest {
            val analyzer = FakeAnalyzer(filedByAi("KAESE" to null))
            val tidier =
                FakeTidier { TidyResult.Sorted(listOf(TidyProposal(0, LineBucket.TIDY, "Gouda", "Käse", null))) }
            val model = viewModel(analyzer, tidier)
            model.setAnalyzeWithAi(true)

            model.together("a", "b")

            assertEquals(listOf(false, false), analyzer.filing)
            assertEquals(listOf("KAESE"), tidier.asked.map { it.name })
            assertEquals(
                "Gouda",
                model
                    .batch()
                    .batch.lines
                    .single()
                    .line.savedName,
            )
        }

    @Test
    fun aSingleReceiptIsReadAndFiledInOneRequest() =
        runTest {
            val analyzer = FakeAnalyzer(filedByAi("KAESE" to cheese))
            val model = viewModel(analyzer)
            model.setAnalyzeWithAi(true)

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(listOf(true), analyzer.filing)
        }

    @Test
    fun theAiReadsThreePicturesAtATime() =
        runTest {
            val open = CompletableDeferred<Unit>()
            val analyzer = FakeAnalyzer(aiReceipt).apply { gate = open }
            val model = viewModel(analyzer)
            model.setAnalyzeWithAi(true)

            model.filesPicked(listOf("a", "b", "c", "d", "e"))
            withContext(Dispatchers.Default) {
                withTimeout(SETTLE_TIMEOUT_MS) { while (analyzer.asked.size < 3) kotlinx.coroutines.delay(10) }
                kotlinx.coroutines.delay(300)
            }
            assertEquals(3, analyzer.asked.size)

            open.complete(Unit)
            model.settle()
            assertEquals(5, analyzer.asked.size)
            assertEquals(ReceiptImportState.Choose(5), model.state.value)
        }

    @Test
    fun withoutTheSwitchNoPictureGoesToTheAi() =
        runTest {
            val analyzer = FakeAnalyzer(aiReceipt)
            val model = viewModel(analyzer)

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(emptyList(), analyzer.asked)
            assertEquals(
                listOf("Milch", "Eier"),
                model
                    .review()
                    .review.lines
                    .map { it.name },
            )
        }

    @Test
    fun withTheSwitchTheAiReadsTheReceipt() =
        runTest {
            val analyzer = FakeAnalyzer(aiReceipt)
            val model = viewModel(analyzer)
            model.setAnalyzeWithAi(true)

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(listOf("a"), analyzer.asked)
            assertEquals(
                listOf("KAESE"),
                model
                    .review()
                    .review.lines
                    .map { it.name },
            )
            assertEquals(null, model.review().review.readNote)
            assertEquals("a", model.review().review.image)
        }

    @Test
    fun whenTheAiFailsThePhoneReadsItAndSaysSo() =
        runTest {
            val model = viewModel(FakeAnalyzer(AnalyzeResult.Failed("No connection to the AI.")))
            model.setAnalyzeWithAi(true)

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(
                listOf("Milch", "Eier"),
                model
                    .review()
                    .review.lines
                    .map { it.name },
            )
            assertEquals(
                "No connection to the AI. This was read on the phone instead.",
                model.review().review.readNote,
            )
        }

    @Test
    fun theSwitchStaysOffWithoutAKey() =
        runTest {
            val analyzer = FakeAnalyzer(aiReceipt, available = false)
            val model = viewModel(analyzer)
            model.setAnalyzeWithAi(true)

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(false, model.analyzeWithAi.value)
            assertEquals(emptyList(), analyzer.asked)
        }

    @Test
    fun skippingSavesNothingForThatReceipt() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a", "b"))
            model.settle()
            model.reviewOneByOne()
            model.settle()

            model.skip()
            model.settle()
            model.save()
            model.settle()

            assertEquals(ReceiptImportState.Done(ImportSummary(saved = 1, prices = 2, skipped = 1)), model.state.value)
            assertEquals(
                setOf(LocalDate(2026, 10, 12)),
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .map { it.boughtOn }
                    .toSet(),
            )
        }

    @Test
    fun unreadableImagesAreCountedAndTheRestIsStillReviewed() =
        runTest {
            val model = viewModel()

            model.filesPicked(listOf("bad", "a"))

            model.settle()

            model.reviewOneByOne()

            model.settle()
            model.save()
            model.settle()

            assertEquals(
                ReceiptImportState.Done(ImportSummary(saved = 1, prices = 2, unreadable = 1)),
                model.state.value,
            )
        }

    @Test
    fun ifNothingCanBeReadNothingIsReviewed() =
        runTest {
            val model = viewModel()

            model.filesPicked(listOf("bad"))

            model.settle()

            assertTrue(model.state.value is ReceiptImportState.Failed)
        }

    @Test
    fun theSameReceiptTwiceIsReportedAsDuplicate() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a", "a"))
            model.settle()
            model.reviewOneByOne()
            model.settle()

            model.save()

            model.settle()
            model.save()
            model.settle()

            assertEquals(
                ReceiptImportState.Done(ImportSummary(saved = 1, prices = 2, duplicates = 1)),
                model.state.value,
            )
            assertEquals(
                2,
                shopping
                    .observePriceBook()
                    .first()
                    .prices.size,
            )
        }

    @Test
    fun theShopChosenForOneReceiptIsNotGuessedForTheNext() =
        runTest {
            val shop = shopping.addShop(ShopDraft("Lidl"))
            val model = viewModel()
            model.filesPicked(listOf("a", "b"))
            model.settle()
            model.reviewOneByOne()
            model.settle()

            model.setShop(shop)
            model.save()
            model.settle()

            assertEquals(null, model.review().review.shopId)
        }

    @Test
    fun aNewBranchIsCreatedAsAShopWhenSavedAndOnlyOncePerBatch() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("new1", "new2"))
            model.settle()
            model.reviewOneByOne()
            model.settle()
            assertEquals(
                "Lidl Leinfelden-Echterdingen",
                model
                    .review()
                    .review.proposedShop
                    ?.name,
            )
            // Nothing is created before the user saves.
            assertEquals(emptyList(), shopping.observeShops().first())

            model.useProposedShop()
            model.save()
            model.settle()
            // The next receipt has the postal code of the shop that now exists, so it is chosen.
            assertTrue(model.review().review.shopId != null)
            model.save()
            model.settle()

            val shops = shopping.observeShops().first()
            assertEquals(listOf("Lidl Leinfelden-Echterdingen"), shops.map { it.name })
            assertEquals("70771", shops.single().postalCode)
            assertEquals(
                setOf(shops.single().id),
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .map { it.shopId }
                    .toSet(),
            )
        }

    @Test
    fun theProposedShopIsNotCreatedUnlessTheUserChoosesIt() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("new1"))
            model.settle()

            model.save()
            model.settle()

            assertEquals(emptyList(), shopping.observeShops().first())
        }

    @Test
    fun theAiSortsTheLinesAndTheUserConfirmsBeforeAnythingIsSaved() =
        runTest {
            shopping.addPrice("Gouda", "Käse", 500, null, LocalDate(2026, 10, 1))
            val tidier =
                FakeTidier {
                    TidyResult.Sorted(
                        listOf(
                            TidyProposal(0, LineBucket.TIDY, "Vollmilch", "Milch", PackSize(1000.0, PackUnit.ML)),
                            TidyProposal(1, LineBucket.DROP),
                        ),
                    )
                }
            val model = viewModel(tidier)

            model.filesPicked(listOf("a"))
            model.settle()

            val lines = model.review().review.lines
            assertEquals(LineBucket.TIDY, lines[0].bucket)
            assertEquals(LineBucket.DROP, lines[1].bucket)
            // Only names, prices and the existing groups were sent.
            assertEquals(listOf("Milch", "Eier"), tidier.asked.map { it.name })
            assertEquals(listOf("Käse"), tidier.groups)
            // Nothing is stored until the user saves.
            assertEquals(
                1,
                shopping
                    .observePriceBook()
                    .first()
                    .prices.size,
            )

            model.save()
            model.settle()

            val book = shopping.observePriceBook().first()
            val milk = book.products.single { it.name == "Vollmilch" }
            assertEquals("Milch", milk.group)
            assertEquals(PackSize(1000.0, PackUnit.ML), milk.packSize)
            assertEquals(setOf("Gouda", "Vollmilch"), book.products.map { it.name }.toSet())
        }

    @Test
    fun whenTheAiFailsTheLinesStayAsPrintedAndTheUserIsTold() =
        runTest {
            val model = viewModel(FakeTidier { TidyResult.Unavailable("No connection to the AI.") })

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(
                listOf(LineBucket.KEEP, LineBucket.KEEP),
                model
                    .review()
                    .review.lines
                    .map { it.bucket },
            )
            assertEquals("No connection to the AI.", model.review().aiNote)
            model.save()
            model.settle()
            assertEquals(
                setOf("Milch", "Eier"),
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .map { it.name }
                    .toSet(),
            )
        }

    @Test
    fun withAiOffNothingIsSortedAndNothingIsSaid() =
        runTest {
            val model = viewModel(FakeTidier { TidyResult.Off })

            model.filesPicked(listOf("a"))
            model.settle()

            assertEquals(null, model.review().aiNote)
            assertEquals(
                listOf(LineBucket.KEEP, LineBucket.KEEP),
                model
                    .review()
                    .review.lines
                    .map { it.bucket },
            )
        }

    @Test
    fun aLineTheUserMovedBackIsSavedAsPrinted() =
        runTest {
            val model =
                viewModel(
                    FakeTidier { TidyResult.Sorted(listOf(TidyProposal(0, LineBucket.TIDY, "Vollmilch", "Milch"))) },
                )
            model.filesPicked(listOf("a"))
            model.settle()

            model.moveLine(0, LineBucket.KEEP)
            model.save()
            model.settle()

            assertEquals(
                setOf("Milch", "Eier"),
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .map { it.name }
                    .toSet(),
            )
        }

    @Test
    fun editsAndSkippedLinesDecideWhatIsSaved() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a"))
            model.settle()

            model.moveLine(0, LineBucket.DROP)
            model.editLine(
                1,
                "Eier Freiland",
                249,
                model
                    .review()
                    .review.lines[1]
                    .unit,
            )
            model.save()
            model.settle()

            val book = shopping.observePriceBook().first()
            assertEquals(listOf("Eier Freiland"), book.products.map { it.name })
            assertEquals(listOf(249), book.prices.map { it.amountCents })
        }
}
