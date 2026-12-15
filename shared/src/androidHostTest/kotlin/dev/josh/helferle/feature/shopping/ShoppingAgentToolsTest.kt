package dev.josh.helferle.feature.shopping

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.ai.AgentModule
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.shopping.ai.ShoppingAgentTools
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.todo.ai.TodoAgentTools
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ShoppingAgentToolsTest {
    private var now = 1_000L
    private val database =
        HelferleDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) },
        )
    private val shopping =
        ShoppingUseCases(SqlDelightShoppingRepository(database), RandomIdGenerator, TimeProvider { now++ })
    private val module = ShoppingAgentTools(shopping)
    private val toolbox = AgentToolbox(listOf(AgentModule("shopping", "lists", module.tools, module.handlers)))

    private suspend fun call(
        name: String,
        input: JsonObject,
    ) = module.tools.first { it.spec.name == name }.run(input)

    private fun addInput(
        list: String,
        vararg items: Pair<String, Double?>,
    ) = buildJsonObject {
        put("list", list)
        putJsonArray("items") {
            items.forEach { (name, amount) ->
                addJsonObject {
                    put("name", name)
                    amount?.let { put("amount", it) }
                }
            }
        }
    }

    private suspend fun amounts(listId: String) =
        shopping.observeItems(listId).first().associate { it.name to it.quantity }

    @Test
    fun theListsToolShowsTheShopOfEachList() =
        runTest {
            val weekly = shopping.addList("Weekly")
            shopping.addList("Party")
            shopping.setListShop(weekly, shopping.addShop(ShopDraft(name = "REWE", postalCode = "68199")))

            val outcome = assertIs<ToolOutcome.Data>(call("shopping_lists", buildJsonObject { }))

            val lists =
                outcome.json.jsonObject
                    .getValue("lists")
                    .jsonArray
                    .map { it.jsonObject }
            assertEquals(listOf("REWE", null), lists.map { it["shop"]?.jsonPrimitive?.content })
        }

    @Test
    fun oneCardAddsSeveralItemsAndUndoRestoresTheList() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Milk")
            shopping.deleteItem(shopping.addItem(list, "Eggs").id)

            val input = addInput("weekly", "milk" to 2.0, "eggs" to null, "Bread" to null)
            val action = assertIs<ToolOutcome.Action>(call("shopping_add_items", input)).action
            assertEquals("Add to Weekly: milk (2), eggs, Bread", action.summary)
            assertEquals(mapOf("Milk" to 1.0), amounts(list))

            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(mapOf("Milk" to 3.0, "Eggs" to 1.0, "Bread" to 1.0), amounts(list))

            handler.undo(action.payload, undoData)
            assertEquals(mapOf("Milk" to 1.0), amounts(list))
        }

    @Test
    fun aMissingListIsCreatedAndRemovedByUndo() =
        runTest {
            val action =
                assertIs<ToolOutcome.Action>(call("shopping_add_items", addInput("Party", "Chips" to null))).action
            assertEquals("New list Party: Chips", action.summary)

            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(listOf("Party"), shopping.observeLists().first().map { it.name })

            handler.undo(action.payload, undoData)
            assertTrue(shopping.observeLists().first().isEmpty())
        }

    @Test
    fun badInputAndUnknownIdsAreRejected() =
        runTest {
            val twice = addInput("Weekly", "Milk" to null, "milk" to null)
            assertFailsWith<IllegalArgumentException> { call("shopping_add_items", twice) }

            val made = buildJsonObject { put("id", "made-up") }
            assertIs<ToolOutcome.Error>(call("shopping_delete_item", made))
            val unknown = buildJsonObject { put("list", "Nope") }
            assertIs<ToolOutcome.Error>(call("shopping_items", unknown))
        }

    /** The API allows at most 20 strict tools and 24 optional parameters per request. */
    @Test
    fun allToolsFitTheStrictModeLimits() {
        val todos = TodoUseCases(SqlDelightTodoRepository(database), RandomIdGenerator, TimeProvider { now++ })
        val specs = (TodoAgentTools(todos).tools + module.tools).map { it.spec }

        fun optional(element: JsonElement): Int =
            when (element) {
                is JsonObject -> {
                    val properties = (element["properties"] as? JsonObject)?.size ?: 0
                    val required = (element["required"] as? JsonArray)?.size ?: 0
                    properties - required + element.values.sumOf { optional(it) }
                }

                is JsonArray -> {
                    element.sumOf { optional(it) }
                }

                else -> {
                    0
                }
            }

        assertTrue(specs.size <= 20, "${specs.size} tools")
        val count = specs.sumOf { optional(it.inputSchema) }
        assertTrue(count <= 24, "$count optional parameters")
    }
}
