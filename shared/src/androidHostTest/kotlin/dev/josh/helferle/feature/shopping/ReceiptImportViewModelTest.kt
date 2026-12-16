package dev.josh.helferle.feature.shopping

import androidx.compose.runtime.Composable
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.NoReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import dev.josh.helferle.feature.shopping.receipt.ReceiptTidier
import dev.josh.helferle.feature.shopping.receipt.TidyInput
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import dev.josh.helferle.feature.shopping.receipt.TidyResult
import dev.josh.helferle.feature.shopping.ui.ImportSummary
import dev.josh.helferle.feature.shopping.ui.ReceiptImportState
import dev.josh.helferle.feature.shopping.ui.ReceiptImportViewModel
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
            "new1" to branch + receipt("05.10.26", "3,34"),
            "new2" to branch + receipt("12.10.26", "3,34"),
        )

    private val scanner =
        object : ReceiptScanner {
            @Composable
            override fun rememberPicker(onPicked: (List<String>) -> Unit): () -> Unit = { }

            override suspend fun readRows(file: String): List<String> = files.getValue(file)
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

    @Test
    fun skippingSavesNothingForThatReceipt() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a", "b"))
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
