package dev.josh.helferle.feature.shopping

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.shopping.ai.PriceAgentTools
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AliasChanges
import dev.josh.helferle.feature.shopping.receipt.ReceiptPriceRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PriceAgentToolsTest {
    private var now = 1_000L
    private val database =
        HelferleDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) },
        )
    private val shopping =
        ShoppingUseCases(SqlDelightShoppingRepository(database), RandomIdGenerator, TimeProvider { now++ })
    private val module = PriceAgentTools(shopping)

    private suspend fun call(
        name: String,
        input: JsonObjectBuilder.() -> Unit = {},
    ) = module.tools.first { it.spec.name == name }.run(buildJsonObject(input))

    private suspend fun data(
        name: String,
        input: JsonObjectBuilder.() -> Unit = {},
    ): JsonObject = assertIs<ToolOutcome.Data>(call(name, input)).json.jsonObject

    private fun JsonObject.value(name: String) = this[name]?.jsonPrimitive?.content

    private fun JsonObjectBuilder.items(vararg items: Pair<String, Double>) {
        putJsonArray("items") {
            items.forEach { (name, amount) ->
                addJsonObject {
                    put("name", name)
                    put("amount", amount)
                }
            }
        }
    }

    private suspend fun bought(
        name: String,
        cents: Int,
        shopId: String? = null,
        day: Int = 1,
    ) {
        shopping.importReceipt(
            shopId,
            LocalDate(2026, 10, day),
            cents,
            listOf(ReceiptPriceRow(name, "", cents, PriceUnit.PIECE)),
            AliasChanges(emptyList(), emptySet()),
        )
    }

    @Test
    fun productsComeWithTheirLastPriceMostBoughtFirst() =
        runTest {
            bought("Brot", 199)
            bought("Milch", 109, day = 2)
            bought("Milch", 119, day = 3)

            val products = data("prices_products").getValue("products").jsonArray.map { it.jsonObject }

            assertEquals(listOf("Milch", "Brot"), products.map { it.value("name") })
            assertEquals("1,19 € per piece", products.first().value("price"))
            assertEquals("2", products.first().value("times_bought"))
        }

    @Test
    fun productsCanBeSearchedAndLimitedToAShop() =
        runTest {
            val lidl = shopping.addShop(ShopDraft(name = "Lidl"))
            bought("Milch", 109, shopId = lidl)
            bought("Brot", 199)

            val atLidl = data("prices_products") { put("shop", "lidl") }.getValue("products").jsonArray
            assertEquals(listOf("Milch"), atLidl.map { it.jsonObject.value("name") })

            val bread = data("prices_products") { put("search", "bro") }.getValue("products").jsonArray
            assertEquals(listOf("Brot"), bread.map { it.jsonObject.value("name") })
        }

    @Test
    fun theNameOfAChainFindsAllItsShops() =
        runTest {
            val west = shopping.addShop(ShopDraft(name = "Lidl West"))
            val east = shopping.addShop(ShopDraft(name = "Lidl Ost"))
            bought("Milch", 109, shopId = west)
            bought("Brot", 199, shopId = east)
            bought("Kaffee", 599, shopId = shopping.addShop(ShopDraft(name = "REWE")))

            val atLidl = data("prices_products") { put("shop", "Lidl") }.getValue("products").jsonArray

            assertEquals(setOf("Milch", "Brot"), atLidl.map { it.jsonObject.value("name") }.toSet())
        }

    @Test
    fun ofSeveralShopsWithTheNameTheListsOwnIsUsed() =
        runTest {
            val west = shopping.addShop(ShopDraft(name = "Lidl West"))
            val east = shopping.addShop(ShopDraft(name = "Lidl Ost"))
            bought("Milch", 109, shopId = west)
            bought("Milch", 139, shopId = east, day = 2)
            val list = shopping.addList("Woche")
            shopping.setListShop(list, west)

            val result =
                data("prices_estimate") {
                    put("list", "Woche")
                    put("shop", "Lidl")
                    items("Milch" to 1.0)
                }

            assertEquals("Lidl West", result.value("shop"))
            assertEquals("1,09 €", result.value("total"))
        }

    @Test
    fun anUnknownShopIsAnErrorThatNamesTheKnownOnes() =
        runTest {
            shopping.addShop(ShopDraft(name = "Lidl"))

            val outcome = assertIs<ToolOutcome.Error>(call("prices_products") { put("shop", "Aldi") })

            assertTrue("Lidl" in outcome.message)
        }

    @Test
    fun anIdeaIsAddedUpAndComparedWithTheBudget() =
        runTest {
            bought("Milch", 119)
            bought("Brot", 199)

            val fits =
                data("prices_estimate") {
                    items("Milch" to 2.0, "Brot" to 1.0)
                    put("budget_euros", 5)
                }
            assertEquals("4,37 €", fits.value("total"))
            assertEquals("0,63 €", fits.value("fits_with_left"))

            val over =
                data("prices_estimate") {
                    items("Milch" to 2.0, "Brot" to 1.0)
                    put("budget_euros", 4)
                }
            assertEquals("0,37 €", over.value("over_by"))
            assertNull(over.value("fits_with_left"))
        }

    @Test
    fun anItemWithoutHistoryIsUnknownAndNotGuessed() =
        runTest {
            bought("Milch", 119)

            val result = data("prices_estimate") { items("Milch" to 1.0, "Safran" to 1.0) }

            val prices = result.getValue("items").jsonArray.map { it.jsonObject.value("price") }
            assertEquals(listOf("1,19 €", "unknown"), prices)
            assertEquals("1", result.value("items_without_price"))
        }

    @Test
    fun anExistingListIsPricedTogetherWithTheNewItems() =
        runTest {
            bought("Milch", 119)
            bought("Brot", 199)
            val list = shopping.addList("Woche")
            shopping.addItem(list, "Milch")

            val result =
                data("prices_estimate") {
                    put("list", "woche")
                    items("Brot" to 1.0)
                }

            assertEquals("3,18 €", result.value("total"))
            assertEquals(1, shopping.observeItems(list).first().size)
        }

    @Test
    fun nothingToPriceIsAnError() =
        runTest {
            assertIs<ToolOutcome.Error>(call("prices_estimate"))
        }
}
