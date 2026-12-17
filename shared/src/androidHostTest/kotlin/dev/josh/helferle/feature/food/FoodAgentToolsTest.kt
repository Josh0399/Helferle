package dev.josh.helferle.feature.food

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.ai.AgentAction
import dev.josh.helferle.core.ai.AgentModule
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.cookbook.data.SqlDelightRecipeRepository
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.food.ai.FoodAgentTools
import dev.josh.helferle.feature.food.data.SqlDelightFoodRepository
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodUseCases
import dev.josh.helferle.feature.food.domain.FoodValues
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class FoodAgentToolsTest {
    private var now = 1_000L
    private var today = LocalDate(2026, 12, 17)
    private var recipesAllowed = true
    private val database =
        HelferleDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) },
        )
    private val time = TimeProvider { now++ }
    private val food = FoodUseCases(SqlDelightFoodRepository(database), RandomIdGenerator, time)
    private val cookbook = CookbookUseCases(SqlDelightRecipeRepository(database), RandomIdGenerator, time)
    private val module = FoodAgentTools(food, cookbook, { recipesAllowed }) { today }
    private val toolbox = AgentToolbox(listOf(AgentModule("food", "food", module.tools, module.handlers)))

    private val chili = RecipeDraft(name = "Chili", nutrition = Nutrition(kcal = 620, protein = 45))

    private suspend fun call(
        name: String,
        input: JsonObject,
    ) = module.tools.first { it.spec.name == name }.run(input)

    private suspend fun action(
        name: String,
        input: JsonObject,
    ): AgentAction = assertIs<ToolOutcome.Action>(call(name, input)).action

    private fun logInput(entry: JsonObjectBuilder.() -> Unit) =
        buildJsonObject {
            putJsonArray("entries") {
                addJsonObject {
                    put("meal", "lunch")
                    entry()
                }
            }
        }

    private suspend fun entries() = food.observeDay(LocalDate(2026, 12, 17)).first().map { it.draft }

    @Test
    fun aSavedMealIsLoggedByPortionAndUndone() =
        runTest {
            val id = cookbook.add(chili)

            val action = action("food_log", logInput { put("recipe_id", id) })
            assertEquals("Log for 2026-12-17: Chili (620 kcal)", action.summary)
            assertTrue(entries().isEmpty())

            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(FoodValues(620.0, protein = 45.0), entries().single().values)

            handler.undo(action.payload, undoData)
            assertTrue(entries().isEmpty())
        }

    @Test
    fun aCardConfirmedTomorrowStillLogsForTheDayItWasMade() =
        runTest {
            val id = cookbook.add(chili)
            val action = action("food_log", logInput { put("recipe_id", id) })

            today = LocalDate(2026, 12, 18)
            toolbox.handler(action.type).apply(action.payload)

            assertEquals(1, entries().size)
        }

    @Test
    fun aWeekIsPlannedInOneCardWithADayPerEntry() =
        runTest {
            val id = cookbook.add(chili)
            val input =
                buildJsonObject {
                    putJsonArray("entries") {
                        listOf("2026-12-18", "2026-12-19", "2026-12-25").forEach { day ->
                            addJsonObject {
                                put("meal", "dinner")
                                put("day", day)
                                put("recipe_id", id)
                            }
                        }
                    }
                }

            val action = action("food_log", input)
            assertEquals(
                "Log 2026-12-18: Chili (620 kcal); 2026-12-19: Chili (620 kcal); 2026-12-25: Chili (620 kcal)",
                action.summary,
            )
            toolbox.handler(action.type).apply(action.payload)

            val days = food.observeRange(LocalDate(2026, 12, 18), LocalDate(2027, 1, 1)).first().map { it.draft.day }
            assertEquals(listOf("2026-12-18", "2026-12-19", "2026-12-25"), days.map { it.toString() })
        }

    @Test
    fun aFoodIsLoggedByAmount() =
        runTest {
            val id = food.addFood(FoodDraft("Skyr", FoodValues(64.0)))
            val input =
                logInput {
                    put("food_id", id)
                    put("amount", 250)
                }

            val action = action("food_log", input)
            toolbox.handler(action.type).apply(action.payload)

            assertEquals(160.0, entries().single().values.kcal)
        }

    @Test
    fun ownValuesAreMarkedAsEstimate() =
        runTest {
            val input =
                logInput {
                    put("name", "Pizza")
                    put("kcal", 700)
                }

            val action = action("food_log", input)
            assertEquals("Log for 2026-12-17: Pizza (~700 kcal)", action.summary)
            toolbox.handler(action.type).apply(action.payload)

            assertTrue(entries().single().estimated)
        }

    @Test
    fun recipesStayHiddenWithoutCookbookAccess() =
        runTest {
            val id = cookbook.add(chili)
            recipesAllowed = false

            val found = assertIs<ToolOutcome.Data>(call("food_search", buildJsonObject { })).json
            assertFalse("Chili" in found.toString())
            assertFailsWith<IllegalArgumentException> { call("food_log", logInput { put("recipe_id", id) }) }
        }

    @Test
    fun aLoggedRecipeKeepsItsNameToItselfWithoutCookbookAccess() =
        runTest {
            val id = cookbook.add(chili)
            val logged = action("food_log", logInput { put("recipe_id", id) })
            toolbox.handler(logged.type).apply(logged.payload)
            recipesAllowed = false

            val day = assertIs<ToolOutcome.Data>(call("food_day", buildJsonObject { })).json.toString()
            assertFalse("Chili" in day)
            assertTrue("620" in day)

            val entryId =
                food
                    .observeDay(today)
                    .first()
                    .single()
                    .id
            val input =
                buildJsonObject {
                    put("id", entryId)
                    put("day", "2026-12-17")
                }
            assertFalse("Chili" in action("food_entry_delete", input).summary)
        }

    @Test
    fun aBadEntryIsRejectedBeforeThereIsACard() =
        runTest {
            assertFailsWith<IllegalArgumentException> {
                call(
                    "food_log",
                    logInput {
                        put("name", "Pizza")
                        put("kcal", -5)
                    },
                )
            }
        }

    @Test
    fun aDeletedEntryComesBackWithUndo() =
        runTest {
            val logged =
                action(
                    "food_log",
                    logInput {
                        put("name", "Pizza")
                        put("kcal", 700)
                    },
                )
            toolbox.handler(logged.type).apply(logged.payload)
            val id =
                food
                    .observeDay(today)
                    .first()
                    .single()
                    .id
            val input =
                buildJsonObject {
                    put("id", id)
                    put("day", "2026-12-17")
                }

            val action = action("food_entry_delete", input)
            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertTrue(entries().isEmpty())

            handler.undo(action.payload, undoData)
            assertEquals(1, entries().size)
        }

    @Test
    fun aNewFoodIsSavedOnce() =
        runTest {
            val input =
                buildJsonObject {
                    put("name", "Haferflocken")
                    put("kcal", 372)
                }

            val action = action("food_save", input)
            toolbox.handler(action.type).apply(action.payload)

            assertIs<ToolOutcome.Error>(call("food_save", input))
        }
}
