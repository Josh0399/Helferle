package dev.josh.helferle.feature.shopping

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceSource
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.price.estimatePrice
import dev.josh.helferle.feature.shopping.receipt.ReceiptImportResult
import dev.josh.helferle.feature.shopping.receipt.ReceiptPriceRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class ShoppingPricesTest {
    private var counter = 0
    private var now = 1_000L
    private val ids = IdGenerator { "id-${counter++}" }
    private val time = TimeProvider { now++ }

    private val shopping =
        run {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            HelferleDatabase.Schema.create(driver)
            ShoppingUseCases(SqlDelightShoppingRepository(HelferleDatabase(driver)), ids, time)
        }

    private val day = LocalDate(2026, 12, 14)

    @Test
    fun aPriceCreatesItsProductAndTheSecondPriceReusesIt() =
        runTest {
            val shop = shopping.addShop(ShopDraft("Lidl"))

            val first = shopping.addPrice(" Milch 3,8% ", "Milch", 135, shop, day, PriceSource.RECEIPT)
            val second = shopping.addPrice("milch 3,8%", " milch ", 139, shop, day)

            assertEquals(first, second)
            val book = shopping.observePriceBook().first()
            assertEquals(listOf("Milch 3,8%"), book.products.map { it.name })
            assertEquals(listOf(135, 139), book.prices.map { it.amountCents })
            assertEquals(PriceSource.RECEIPT, book.prices.first().source)
        }

    @Test
    fun theSameNameInAnotherGroupIsStillTheSameProduct() =
        runTest {
            // A receipt import has no group (the product is its own group), "Remember a price" has one.
            val imported = shopping.addPrice("Frische Milch", "", 119, null, day, PriceSource.RECEIPT)
            val remembered = shopping.addPrice("frische  milch", "Milch", 125, null, day)

            assertEquals(imported, remembered)
            val book = shopping.observePriceBook().first()
            assertEquals(1, book.products.size)
            assertEquals(2, book.prices.size)
            // The product was its own group, so it takes the group that was given.
            assertEquals("Milch", book.products.single().group)
        }

    @Test
    fun aGroupThatWasChosenIsNotOverwrittenByAnAutomaticOne() =
        runTest {
            shopping.addPrice("Frische Milch", "Milch", 119, null, day)
            shopping.addPrice("Frische Milch", "", 125, null, day)

            assertEquals(
                "Milch",
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .single()
                    .group,
            )
        }

    @Test
    fun aProductCanBeRenamedRegroupedAndGivenAPackSize() =
        runTest {
            val id = shopping.addPrice("Skyr Nat", "", 229, null, day)

            shopping.updateProduct(id, " Skyr natur ", " Skyr ", PackSize(450.0, PackUnit.G))

            val product =
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .single()
            assertEquals("Skyr natur", product.name)
            assertEquals("Skyr", product.group)
            assertEquals(PackSize(450.0, PackUnit.G), product.packSize)

            // A blank group means the product is its own group again; no pack size clears it.
            shopping.updateProduct(id, "Skyr natur", " ", null)
            val cleared =
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .single()
            assertEquals("Skyr natur", cleared.group)
            assertNull(cleared.packSize)
        }

    @Test
    fun aProductCannotTakeTheNameOfAnotherOne() =
        runTest {
            shopping.addPrice("Milch", "", 135, null, day)
            val skyr = shopping.addPrice("Skyr", "", 129, null, day)

            assertFailsWith<IllegalArgumentException> { shopping.updateProduct(skyr, "milch", "", null) }
            // Keeping its own name (in other letters) is fine.
            shopping.updateProduct(skyr, "SKYR", "", null)
        }

    @Test
    fun aDeletedProductCanBeRestored() =
        runTest {
            val id = shopping.addPrice("Skyr", "", 129, null, day)

            shopping.deleteProduct(id)
            assertEquals(
                0,
                shopping
                    .observePriceBook()
                    .first()
                    .products.size,
            )
            shopping.restoreProduct(id)

            assertEquals(
                "Skyr",
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .single()
                    .name,
            )
        }

    @Test
    fun theUnitOfAPriceIsStored() =
        runTest {
            shopping.addPrice("Gouda", "Käse", 1000, null, day, unit = PriceUnit.KG)

            assertEquals(
                PriceUnit.KG,
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .single()
                    .unit,
            )
        }

    @Test
    fun aBlankGroupMeansTheProductIsItsOwnGroup() =
        runTest {
            shopping.addPrice("Skyr", " ", 129, null, day)

            assertEquals(
                "Skyr",
                shopping
                    .observePriceBook()
                    .first()
                    .products
                    .single()
                    .group,
            )
        }

    @Test
    fun anItemGetsAnEstimateFromTheStoredPrices() =
        runTest {
            val shop = shopping.addShop(ShopDraft("Lidl"))
            val list = shopping.addList("Weekly")
            shopping.setListShop(list, shop)
            shopping.addPrice("Biol. Fri.Milch 3,8%", "Milch", 135, shop, day)
            val item = shopping.addItem(list, "Milch").id

            val book = shopping.observePriceBook().first()
            val saved = shopping.observeItems(list).first().single { it.id == item }

            assertEquals(135, estimatePrice(saved, shop, book)?.lineCents)
        }

    @Test
    fun aChosenProductAndATypedPriceExcludeEachOther() =
        runTest {
            val list = shopping.addList("Weekly")
            val item = shopping.addItem(list, "Milch").id
            val product = shopping.addPrice("Frische Milch", "Milch", 125, null, day)

            shopping.chooseProduct(item, product)
            var saved = shopping.observeItems(list).first().single()
            assertEquals(product, saved.productId)
            assertNull(saved.customPriceCents)

            shopping.setCustomPrice(item, 99)
            saved = shopping.observeItems(list).first().single()
            assertNull(saved.productId)
            assertEquals(99, saved.customPriceCents)

            shopping.setCustomPrice(item, null)
            saved = shopping.observeItems(list).first().single()
            assertNull(saved.productId)
            assertNull(saved.customPriceCents)
        }

    @Test
    fun theChoiceSurvivesShoppingDoneAndRestore() =
        runTest {
            val list = shopping.addList("Weekly")
            val item = shopping.addItem(list, "Milch").id
            shopping.setCustomPrice(item, 99)

            val done = shopping.finishShopping(list)
            shopping.restoreItems(list, done)

            assertEquals(
                99,
                shopping
                    .observeItems(list)
                    .first()
                    .single()
                    .customPriceCents,
            )
        }

    @Test
    fun aDeletedPriceOrProductLeavesTheBook() =
        runTest {
            val product = shopping.addPrice("Milch", "Milch", 135, null, day)
            shopping.addPrice("Milch", "Milch", 140, null, day)

            shopping.deletePrice(
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .first()
                    .id,
            )
            assertEquals(
                listOf(140),
                shopping
                    .observePriceBook()
                    .first()
                    .prices
                    .map { it.amountCents },
            )

            shopping.deleteProduct(product)
            assertEquals(emptyList(), shopping.observePriceBook().first().products)
        }

    private val rows =
        listOf(
            ReceiptPriceRow("Biol. Fri.Milch 3,8%", "Milch", 135, PriceUnit.PIECE),
            ReceiptPriceRow("Kartoffeln Süß", "", 199, PriceUnit.KG),
        )

    @Test
    fun aReceiptStoresItsPricesAtTheShopOnItsDay() =
        runTest {
            val shop = shopping.addShop(ShopDraft("Lidl"))

            val result = shopping.importReceipt(shop, day, 4067, rows)

            assertEquals(ReceiptImportResult.Imported(2), result)
            val book = shopping.observePriceBook().first()
            assertEquals(setOf("Biol. Fri.Milch 3,8%", "Kartoffeln Süß"), book.products.map { it.name }.toSet())
            assertEquals(setOf(shop), book.prices.map { it.shopId }.toSet())
            assertEquals(setOf(PriceSource.RECEIPT), book.prices.map { it.source }.toSet())
            assertEquals(setOf(day), book.prices.map { it.boughtOn }.toSet())
            assertEquals(
                1,
                book.prices
                    .map { it.receiptId }
                    .toSet()
                    .size,
            )
            // A blank group means the product is its own group.
            assertEquals("Kartoffeln Süß", book.products.single { it.name == "Kartoffeln Süß" }.group)
            assertEquals(PriceUnit.KG, book.prices.single { it.amountCents == 199 }.unit)
        }

    @Test
    fun theSameReceiptIsNotStoredTwice() =
        runTest {
            val shop = shopping.addShop(ShopDraft("Lidl"))
            shopping.importReceipt(shop, day, 4067, rows)

            assertEquals(ReceiptImportResult.Duplicate, shopping.importReceipt(shop, day, 4067, rows))
            assertEquals(
                2,
                shopping
                    .observePriceBook()
                    .first()
                    .prices.size,
            )
            // Another total or another day is another receipt.
            assertEquals(ReceiptImportResult.Imported(2), shopping.importReceipt(shop, day, 4068, rows))
            assertEquals(
                ReceiptImportResult.Imported(2),
                shopping.importReceipt(shop, LocalDate(2026, 12, 15), 4067, rows),
            )
        }

    @Test
    fun aReceiptWithoutAShopIsAlsoRecognisedAsADuplicate() =
        runTest {
            shopping.importReceipt(null, day, 500, rows)

            assertEquals(ReceiptImportResult.Duplicate, shopping.importReceipt(null, day, 500, rows))
        }

    @Test
    fun receiptPricesFeedTheEstimate() =
        runTest {
            val shop = shopping.addShop(ShopDraft("Lidl"))
            val list = shopping.addList("Weekly")
            shopping.setListShop(list, shop)
            shopping.importReceipt(shop, day, 4067, rows)
            shopping.addItem(list, "Milch")

            val estimate =
                estimatePrice(shopping.observeItems(list).first().single(), shop, shopping.observePriceBook().first())

            assertEquals(135, estimate?.unitCents)
        }

    @Test
    fun badReceiptsAreRejected() =
        runTest {
            assertFailsWith<IllegalArgumentException> { shopping.importReceipt(null, day, 0, rows) }
            assertFailsWith<IllegalArgumentException> { shopping.importReceipt(null, day, 100, emptyList()) }
            assertFailsWith<IllegalArgumentException> {
                shopping.importReceipt(null, day, 100, listOf(ReceiptPriceRow("Milch", "", 0, PriceUnit.PIECE)))
            }
        }

    @Test
    fun badValuesAreRejected() =
        runTest {
            val list = shopping.addList("Weekly")
            val item = shopping.addItem(list, "Milch").id

            assertFailsWith<IllegalArgumentException> { shopping.addPrice("Milch", "Milch", 0, null, day) }
            assertFailsWith<IllegalArgumentException> { shopping.addPrice(" ", "Milch", 100, null, day) }
            assertFailsWith<IllegalArgumentException> { shopping.setCustomPrice(item, -5) }
        }
}
