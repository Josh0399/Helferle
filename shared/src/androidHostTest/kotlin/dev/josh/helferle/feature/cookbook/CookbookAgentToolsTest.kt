package dev.josh.helferle.feature.cookbook

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.ai.AgentAction
import dev.josh.helferle.core.ai.AgentModule
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.cookbook.ai.CookbookAgentTools
import dev.josh.helferle.feature.cookbook.data.SqlDelightRecipeRepository
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CookbookAgentToolsTest {
    private var now = 1_000L
    private val database =
        HelferleDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) },
        )
    private val time = TimeProvider { now++ }
    private val cookbook = CookbookUseCases(SqlDelightRecipeRepository(database), RandomIdGenerator, time)
    private val shopping = ShoppingUseCases(SqlDelightShoppingRepository(database), RandomIdGenerator, time)
    private val module = CookbookAgentTools(cookbook, shopping)
    private val toolbox = AgentToolbox(listOf(AgentModule("cookbook", "recipes", module.tools, module.handlers)))

    private val porridge =
        RecipeDraft(
            name = "Porridge",
            servings = 2,
            ingredients = listOf(Ingredient("Haferflocken", 120.0, RecipeUnit.G), Ingredient("Salz")),
            steps = listOf("Kochen"),
        )

    private suspend fun call(
        name: String,
        input: JsonObject,
    ) = module.tools.first { it.spec.name == name }.run(input)

    private suspend fun action(
        name: String,
        input: JsonObject,
    ): AgentAction = assertIs<ToolOutcome.Action>(call(name, input)).action

    private fun saveInput(vararg names: String) =
        buildJsonObject {
            putJsonArray("recipes") {
                names.forEach { name ->
                    addJsonObject {
                        put("name", name)
                        put("kcal", 420)
                        putJsonArray("ingredients") {
                            addJsonObject {
                                put("name", "Milch")
                                put("amount", 400)
                                put("unit", "ml")
                            }
                        }
                        putJsonArray("steps") {}
                    }
                }
            }
        }

    private suspend fun names() = cookbook.observeRecipes().first().map { it.name }

    @Test
    fun severalRecipesAreOneCardWithOneUndo() =
        runTest {
            val action = action("recipe_save", saveInput("Curry", "Pasta"))
            assertEquals("Save 2 recipes: Curry, Pasta", action.summary)
            assertTrue(names().isEmpty())

            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            val saved = cookbook.observeRecipes().first()
            assertEquals(listOf("Curry", "Pasta"), saved.map { it.name })
            assertEquals(listOf(Ingredient("Milch", 400.0, RecipeUnit.ML)), saved.first().ingredients)
            assertEquals(420, saved.first().nutrition.kcal)

            handler.undo(action.payload, undoData)
            assertTrue(names().isEmpty())
        }

    @Test
    fun aNameThatExistsOrComesTwiceSavesNothing() =
        runTest {
            cookbook.add(porridge)

            assertIs<ToolOutcome.Error>(call("recipe_save", saveInput("Curry", "porridge")))
            assertIs<ToolOutcome.Error>(call("recipe_save", saveInput("Curry", "curry")))
            assertEquals(listOf("Porridge"), names())
        }

    @Test
    fun anInvalidRecipeIsRejectedBeforeThereIsACard() =
        runTest {
            assertFailsWith<IllegalArgumentException> { call("recipe_save", saveInput(" ")) }
        }

    @Test
    fun anUpdateKeepsWhatIsNotSentAndUndoRemovesWhatItAdded() =
        runTest {
            val id = cookbook.add(porridge)
            val input =
                buildJsonObject {
                    put("id", id)
                    put("kcal", 380)
                }

            val action = action("recipe_update", input)
            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(porridge.copy(nutrition = Nutrition(kcal = 380)), cookbook.find(id)?.toDraft())

            handler.undo(action.payload, undoData)
            assertEquals(porridge, cookbook.find(id)?.toDraft())
        }

    @Test
    fun deleteGoesToTheTrashAndComesBack() =
        runTest {
            val id = cookbook.add(porridge)

            val action = action("recipe_delete", buildJsonObject { put("id", id) })
            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(listOf(id), cookbook.observeTrash().first().map { it.id })

            handler.undo(action.payload, undoData)
            assertEquals(listOf("Porridge"), names())
        }

    @Test
    fun aRecipeGoesOnAListScaledAndComesOffWithUndo() =
        runTest {
            val id = cookbook.add(porridge)
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Haferflocken", 1.0, ShoppingUnit.KG)
            val input =
                buildJsonObject {
                    put("id", id)
                    put("list", "weekly")
                    put("servings", 4)
                }

            val action = action("recipe_to_shopping", input)
            assertEquals("Put \"Porridge\" (4 portions) on Weekly: Haferflocken, Salz", action.summary)

            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(
                mapOf("Haferflocken" to 1.24, "Salz" to 1.0),
                shopping.observeItems(list).first().associate { it.name to it.quantity },
            )

            handler.undo(action.payload, undoData)
            assertEquals(
                mapOf("Haferflocken" to 1.0),
                shopping.observeItems(list).first().associate { it.name to it.quantity },
            )
        }

    @Test
    fun aMissingListIsCreatedAndRemovedByUndo() =
        runTest {
            val id = cookbook.add(porridge)
            val input =
                buildJsonObject {
                    put("id", id)
                    put("list", "Frühstück")
                }

            val action = action("recipe_to_shopping", input)
            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(listOf("Frühstück"), shopping.observeLists().first().map { it.name })

            handler.undo(action.payload, undoData)
            assertTrue(shopping.observeLists().first().isEmpty())
        }

    @Test
    fun unknownIdsAreAnError() =
        runTest {
            val made = buildJsonObject { put("id", "made-up") }
            listOf("recipe_read", "recipe_update", "recipe_delete", "recipe_to_shopping").forEach {
                assertIs<ToolOutcome.Error>(call(it, made))
            }
        }
}
