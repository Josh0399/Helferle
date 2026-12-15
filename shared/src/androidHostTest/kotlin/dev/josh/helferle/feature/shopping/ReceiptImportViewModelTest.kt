package dev.josh.helferle.feature.shopping

import androidx.compose.runtime.Composable
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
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

    private fun viewModel() = ReceiptImportViewModel(scanner, shopping) { LocalDate(2026, 12, 15) }

    private fun ReceiptImportViewModel.review() = assertIs<ReceiptImportState.Review>(state.value)

    // The database works on real threads, so wait (in real time) until reading or saving is over.
    private suspend fun ReceiptImportViewModel.settle() =
        withContext(Dispatchers.Default) {
            withTimeout(SETTLE_TIMEOUT_MS) {
                state.first { it !is ReceiptImportState.Reading && it !is ReceiptImportState.Saving }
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
    fun theShopChosenOnceCarriesOverToTheNextReceipt() =
        runTest {
            val shop = shopping.addShop(ShopDraft("Lidl"))
            val model = viewModel()
            model.filesPicked(listOf("a", "b"))
            model.settle()

            model.setShop(shop)
            model.save()
            model.settle()

            assertEquals(shop, model.review().review.shopId)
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

            model.save()
            model.settle()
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
    fun choosingNoShopDoesNotCreateTheProposedOne() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("new1"))
            model.settle()

            model.setShop(null)
            model.save()
            model.settle()

            assertEquals(emptyList(), shopping.observeShops().first())
        }

    @Test
    fun editsAndSkippedLinesDecideWhatIsSaved() =
        runTest {
            val model = viewModel()
            model.filesPicked(listOf("a"))
            model.settle()

            model.setIncluded(0, false)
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
