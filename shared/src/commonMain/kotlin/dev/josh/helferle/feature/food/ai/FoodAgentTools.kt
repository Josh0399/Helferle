package dev.josh.helferle.feature.food.ai

import dev.josh.helferle.core.ai.ActionHandler
import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.actionHandler
import dev.josh.helferle.core.ai.agentTool
import dev.josh.helferle.core.ai.number
import dev.josh.helferle.core.ai.objectSchema
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.proposedAction
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.food.domain.EntryDraft
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodEntry
import dev.josh.helferle.feature.food.domain.FoodSource
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodUseCases
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.Goals
import dev.josh.helferle.feature.food.domain.MAX_KCAL
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.SourceType
import dev.josh.helferle.feature.food.domain.average
import dev.josh.helferle.feature.food.domain.kcalFromMacros
import dev.josh.helferle.feature.food.domain.total
import dev.josh.helferle.feature.food.domain.totalsByDay
import dev.josh.helferle.feature.food.domain.validated
import dev.josh.helferle.feature.shopping.domain.sameName
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt

private const val MAX_LISTED = 50
private const val MAX_LOGGED = 60

private const val LOG = "food_log"
private const val SAVE = "food_save"
private const val DELETE = "food_entry_delete"
private const val SET_GOALS = "food_set_goals"

/**
 * What the AI can do with the food tracker. Everything goes through [FoodUseCases] (ADR 0005). Recipes are only
 * visible while [recipesAllowed] says so, so this module is no side door into the cookbook.
 */
class FoodAgentTools(
    private val food: FoodUseCases,
    private val cookbook: CookbookUseCases,
    private val recipesAllowed: () -> Boolean,
    private val today: () -> LocalDate,
) {
    val tools: List<AgentTool> =
        listOf(dayTool(), summaryTool(), searchTool(), logTool(), saveTool(), deleteTool(), goalsTool())

    val handlers: List<ActionHandler> = listOf(logHandler(), saveHandler(), deleteHandler(), goalsHandler())

    fun instructions(): String =
        "Food tracker: to log what the user ate or plans to eat, look for it with food_search first and log it by " +
            "food_id or recipe_id. Only if it is not there, give your own estimate of kcal and macros and tell the " +
            "user that it is an estimate. Days in the future are fine: a planned meal is logged on its day and " +
            "counts as tracked, so never refuse because it has not happened yet. Several things, also for " +
            "several days such as a whole week, go into a single food_log call with a day on each entry. " +
            "Daily goals are changed with food_set_goals. " +
            if (recipesAllowed()) {
                "A meal is a recipe in the cookbook. When the user plans or preps a meal to eat later, save it with " +
                    "recipe_save including kcal, protein, carbs and fat for one portion, and do not log it; log a " +
                    "portion by recipe_id when the user says they ate it."
            } else {
                "Saved meals are recipes, and you cannot see them: the user can allow access to the cookbook in " +
                    "the settings."
            }

    // Tools ------------------------------------------------------------------

    private fun dayTool() =
        agentTool(
            name = "food_day",
            description = "What the user ate or planned on one day, with entry ids, totals and the daily goals.",
            strict = false,
            properties = { property("day", "string", "Date as YYYY-MM-DD. Leave out for today.") },
        ) { input ->
            val day = day(input)
            val entries = food.observeDay(day).first()
            val goals = food.observeGoals().first()
            ToolOutcome.Data(
                buildJsonObject {
                    put("day", day.toString())
                    putJsonArray("entries") {
                        entries.forEach { entry ->
                            addJsonObject {
                                put("id", entry.id)
                                put("meal", entry.draft.meal.code)
                                put("name", visibleName(entry))
                                put("amount", entry.draft.amount)
                                put("unit", entry.draft.unit.code)
                                values(entry.draft.values)
                                if (entry.draft.estimated) put("estimated", true)
                            }
                        }
                    }
                    putJsonObject("total") { values(entries.total()) }
                    putJsonObject("goals") {
                        goals.kcal?.let { put("kcal", it) }
                        goals.protein?.let { put("protein", it) }
                        goals.carbs?.let { put("carbs", it) }
                        goals.fat?.let { put("fat", it) }
                    }
                },
            )
        }

    private fun summaryTool() =
        agentTool(
            name = "food_summary",
            description = "Calories per day for a range of dates, and the average over the days with entries.",
            required = listOf("from", "to"),
            strict = false,
            properties = {
                property("from", "string", "First day as YYYY-MM-DD.")
                property("to", "string", "Last day as YYYY-MM-DD.")
            },
        ) { input ->
            val from = date(input.text("from"))
            val to = date(input.text("to"))
            if (from > to || from.toEpochDays() + 366 < to.toEpochDays()) {
                return@agentTool ToolOutcome.Error("Give a range of at most a year, oldest day first")
            }
            val totals = food.observeRange(from, to).first().totalsByDay()
            ToolOutcome.Data(
                buildJsonObject {
                    put("tracked_days", totals.size)
                    totals.average()?.let { putJsonObject("average_per_tracked_day") { values(it) } }
                    putJsonObject("kcal_by_day") {
                        totals.forEach { (day, values) -> put(day.toString(), values.kcal.roundToInt()) }
                    }
                },
            )
        }

    private fun searchTool() =
        agentTool(
            name = "food_search",
            description = "Searches the user's saved foods (values per 100 g or ml) and saved meals (per portion).",
            strict = false,
            properties = { property("query", "string", "Part of the name. Leave out to list everything.") },
        ) { input ->
            val query = input.text("query")?.trim().orEmpty()
            val foods = food.observeFoods().first().filter { it.draft.name.contains(query, ignoreCase = true) }
            val meals =
                if (recipesAllowed()) {
                    cookbook.observeRecipes().first().filter { it.name.contains(query, ignoreCase = true) }
                } else {
                    emptyList()
                }
            ToolOutcome.Data(
                buildJsonObject {
                    putJsonArray("foods") {
                        foods.take(MAX_LISTED).forEach {
                            addJsonObject {
                                put("food_id", it.id)
                                put("name", it.draft.name)
                                it.draft.brand?.let { brand -> put("brand", brand) }
                                put("unit", it.draft.unit.code)
                                putJsonObject("per_100") { values(it.draft.per100) }
                                it.draft.servingAmount?.let { amount -> put("portion_amount", amount) }
                            }
                        }
                    }
                    putJsonArray("meals") {
                        meals.take(MAX_LISTED).forEach {
                            addJsonObject {
                                put("recipe_id", it.id)
                                put("name", it.name)
                                it.nutrition.kcal?.let { kcal -> put("kcal_per_portion", kcal) }
                            }
                        }
                    }
                },
            )
        }

    private fun logTool() =
        agentTool(
            name = LOG,
            description =
                "Logs what the user ate or plans to eat, on any day including future ones, at most $MAX_LOGGED " +
                    "things in one call. Each thing has a food_id (amount in the food's g or ml), a recipe_id " +
                    "(amount in portions), or a name with your estimated kcal, and its own day if it is not the " +
                    "call's day.",
            required = listOf("entries"),
            strict = false,
            properties = {
                property("day", "string", "Default date as YYYY-MM-DD, also in the future. Leave out for today.")
                putJsonObject("entries") {
                    put("type", "array")
                    put(
                        "items",
                        objectSchema(required = listOf("meal")) {
                            property("meal", "string", "Which meal of the day.", Meal.entries.map { it.code })
                            property("day", "string", "Date as YYYY-MM-DD for this entry, if not the call's day.")
                            property("food_id", "string", "Id from food_search.")
                            property("recipe_id", "string", "Id from food_search or recipe_list.")
                            property("amount", "number", "g or ml for a food, portions for a recipe.")
                            property("name", "string", "Only for an estimate: what was eaten.")
                            valueProperties("Only for an estimate, for everything that was eaten of it.")
                        },
                    )
                }
            },
        ) { input ->
            // The day is fixed now: the card may only be confirmed tomorrow.
            val payload = JsonObject(input + ("day" to JsonPrimitive(day(input).toString())))
            val drafts = drafts(payload)

            fun what(list: List<EntryDraft>) =
                list.joinToString(", ") {
                    "${it.name} (${if (it.estimated) "~" else ""}${it.values.kcal.roundToInt()} kcal)"
                }
            val byDay = drafts.groupBy { it.day }
            val summary =
                if (byDay.size == 1) {
                    "Log for ${byDay.keys.single()}: ${what(drafts)}"
                } else {
                    "Log " + byDay.entries.joinToString("; ") { (day, list) -> "$day: ${what(list)}" }
                }
            proposedAction(LOG, payload, summary)
        }

    private fun saveTool() =
        agentTool(
            name = SAVE,
            description = "Saves a new food in the user's food database, with values per 100 g or 100 ml.",
            required = listOf("name", "kcal"),
            strict = false,
            properties = {
                property("name", "string", "Name of the food.")
                property("brand", "string", "Brand, if known.")
                property("unit", "string", "What the values are for: 100 g or 100 ml.", listOf("g", "ml"))
                valueProperties("Per 100 g or ml.")
            },
        ) { input ->
            val draft = foodDraft(input)
            if (food.observeFoods().first().any { sameName(it.draft.name, draft.name) }) {
                return@agentTool ToolOutcome.Error("A food with this name already exists. Use it from food_search.")
            }
            proposedAction(
                SAVE,
                input,
                "Save food \"${draft.name}\" (${draft.per100.kcal.roundToInt()} kcal / 100 ${draft.unit.label})",
            )
        }

    private fun deleteTool() =
        agentTool(
            name = DELETE,
            description = "Deletes one logged entry. The user can undo it.",
            required = listOf("id", "day"),
            strict = false,
            properties = {
                property("id", "string", "Id from food_day.")
                property("day", "string", "The day of the entry as YYYY-MM-DD.")
            },
        ) { input ->
            val entry =
                find(input)
                    ?: return@agentTool ToolOutcome.Error("No entry with this id on that day. Call food_day.")
            proposedAction(DELETE, input, "Delete \"${visibleName(entry)}\" from ${entry.draft.day}")
        }

    private fun goalsTool() =
        agentTool(
            name = SET_GOALS,
            description =
                "Sets the daily goals. Only what you give is changed, the rest stays. Whole numbers: kcal, and " +
                    "protein, carbs and fat in grams. Once protein, carbs and fat are all set, kcal is their sum " +
                    "(4 kcal per g of protein and carbs, 9 per g of fat) and cannot be set on its own. The user " +
                    "removes a goal in the goals dialog.",
            strict = false,
            properties = {
                property("kcal", "integer", "Daily calories.")
                property("protein", "integer", "Protein in grams per day.")
                property("carbs", "integer", "Carbohydrates in grams per day.")
                property("fat", "integer", "Fat in grams per day.")
            },
        ) { input ->
            val before = food.observeGoals().first()
            val after = mergedGoals(before, input)
            if (after == before) return@agentTool ToolOutcome.Error("Nothing would change")
            proposedAction(SET_GOALS, input, "Set goals: ${describe(after)}")
        }

    // Handlers ---------------------------------------------------------------

    private fun goalsHandler() =
        actionHandler(
            type = SET_GOALS,
            apply = { payload ->
                val before = food.observeGoals().first()
                food.saveGoals(mergedGoals(before, payload))
                buildJsonObject {
                    before.kcal?.let { put("kcal", it) }
                    before.protein?.let { put("protein", it) }
                    before.carbs?.let { put("carbs", it) }
                    before.fat?.let { put("fat", it) }
                }
            },
            undo = { _, undoData ->
                food.saveGoals(
                    Goals(
                        undoData.number("kcal")?.roundToInt(),
                        undoData.number("protein")?.roundToInt(),
                        undoData.number("carbs")?.roundToInt(),
                        undoData.number("fat")?.roundToInt(),
                    ),
                )
            },
        )

    private fun logHandler() =
        actionHandler(
            type = LOG,
            apply = { payload ->
                val ids = food.log(drafts(payload))
                buildJsonObject { putJsonArray("ids") { ids.forEach { add(it) } } }
            },
            undo = { _, undoData ->
                food.deleteEntries((undoData["ids"] as JsonArray).map { (it as JsonPrimitive).content })
            },
        )

    private fun saveHandler() =
        actionHandler(
            type = SAVE,
            apply = { payload ->
                val id = food.addFood(foodDraft(payload))
                buildJsonObject { put("id", id) }
            },
            undo = { _, undoData -> food.deleteFood(undoData.text("id")!!) },
        )

    private fun deleteHandler() =
        actionHandler(
            type = DELETE,
            apply = { payload ->
                val entry = requireNotNull(find(payload)) { "This entry does not exist any more" }
                food.deleteEntries(listOf(entry.id))
                buildJsonObject { }
            },
            undo = { payload, _ -> food.restoreEntry(payload.text("id")!!) },
        )

    // Input ------------------------------------------------------------------

    /** An entry logged from a recipe carries the recipe's name, which belongs to the cookbook. */
    private fun visibleName(entry: FoodEntry): String =
        if (entry.draft.source?.type == SourceType.RECIPE && !recipesAllowed()) "Saved meal" else entry.draft.name

    private suspend fun find(input: JsonObject): FoodEntry? =
        food.observeDay(day(input)).first().firstOrNull { it.id == input.text("id") }

    /** The goals after a set call: what is given replaces, the rest stays. Throws if the result is not allowed. */
    private fun mergedGoals(
        current: Goals,
        input: JsonObject,
    ): Goals {
        fun given(name: String): Int? =
            input.number(name)?.let {
                require(it.isFinite() && it > 0 && it <= MAX_KCAL) { "$name must be a whole number above 0" }
                it.roundToInt()
            }

        val merged =
            Goals(
                given("kcal") ?: current.kcal,
                given("protein") ?: current.protein,
                given("carbs") ?: current.carbs,
                given("fat") ?: current.fat,
            )
        val derived = merged.kcalFromMacros()
        val askedKcal = given("kcal")
        require(derived == null || askedKcal == null || askedKcal == derived) {
            "Protein, carbs and fat are all set, so kcal is their sum: $derived. Change the macros to change kcal."
        }
        return merged.validated()
    }

    private fun describe(goals: Goals): String =
        listOfNotNull(
            goals.kcal?.let { "$it kcal" },
            goals.protein?.let { "protein $it g" },
            goals.carbs?.let { "carbs $it g" },
            goals.fat?.let { "fat $it g" },
        ).joinToString(", ")

    private fun day(input: JsonObject): LocalDate = input.text("day")?.let(::date) ?: today()

    private fun date(text: String?): LocalDate =
        requireNotNull(text?.let { runCatching { LocalDate.parse(it) }.getOrNull() }) {
            "Dates must look like 2026-12-31"
        }

    /** The entries of a log call, resolved and checked, so a card never applies only half. */
    private suspend fun drafts(payload: JsonObject): List<EntryDraft> {
        val items = (payload["entries"] as? JsonArray).orEmpty()
        require(items.size in 1..MAX_LOGGED) { "Give between 1 and $MAX_LOGGED entries" }
        val day = day(payload)
        return items.map {
            val item = it as JsonObject
            draft(item, item.text("day")?.let(::date) ?: day).validated()
        }
    }

    private suspend fun draft(
        input: JsonObject,
        day: LocalDate,
    ): EntryDraft {
        val meal =
            requireNotNull(Meal.entries.firstOrNull { it.code == input.text("meal") }) {
                "meal must be one of ${Meal.entries.joinToString { it.code }}"
            }
        val foodId = input.text("food_id")
        val recipeId = input.text("recipe_id")
        return when {
            foodId != null -> {
                val found =
                    requireNotNull(food.observeFoods().first().firstOrNull { it.id == foodId }) {
                        "No food with this id. Call food_search."
                    }
                val amount = requireNotNull(input.number("amount")) { "Give the amount in ${found.draft.unit.label}" }
                EntryDraft(
                    day,
                    meal,
                    found.draft.name,
                    amount,
                    found.draft.unit,
                    found.draft.valuesFor(amount),
                    FoodSource(SourceType.FOOD, foodId),
                )
            }

            recipeId != null -> {
                require(recipesAllowed()) { "The user has not allowed access to the cookbook" }
                val recipe = requireNotNull(cookbook.find(recipeId)) { "No recipe with this id. Call food_search." }
                val kcal =
                    requireNotNull(recipe.nutrition.kcal) {
                        "\"${recipe.name}\" has no calories per portion yet. Add them to the recipe first."
                    }
                val amount = input.number("amount") ?: 1.0
                val portion =
                    FoodValues(
                        kcal.toDouble(),
                        recipe.nutrition.protein?.toDouble(),
                        recipe.nutrition.carbs?.toDouble(),
                        recipe.nutrition.fat?.toDouble(),
                    )
                EntryDraft(
                    day,
                    meal,
                    recipe.name,
                    amount,
                    FoodUnit.PORTION,
                    portion * amount,
                    FoodSource(SourceType.RECIPE, recipeId),
                )
            }

            else -> {
                EntryDraft(
                    day,
                    meal,
                    input.text("name").orEmpty(),
                    1.0,
                    FoodUnit.PORTION,
                    values(input),
                    estimated = true,
                )
            }
        }
    }

    private fun foodDraft(input: JsonObject): FoodDraft =
        FoodDraft(
            name = input.text("name").orEmpty(),
            per100 = values(input),
            unit = FoodUnit.fromCode(input.text("unit") ?: "g"),
            brand = input.text("brand"),
        ).validated()

    private fun values(input: JsonObject): FoodValues =
        FoodValues(
            requireNotNull(input.number("kcal")) { "kcal is missing" },
            input.number("protein"),
            input.number("carbs"),
            input.number("fat"),
        )
}

private fun JsonObjectBuilder.valueProperties(note: String) {
    property("kcal", "number", "Calories. $note")
    property("protein", "number", "Protein in grams. $note")
    property("carbs", "number", "Carbohydrates in grams. $note")
    property("fat", "number", "Fat in grams. $note")
}

private fun JsonObjectBuilder.values(values: FoodValues) {
    put("kcal", values.kcal.roundToInt())
    values.protein?.let { put("protein", it.roundToInt()) }
    values.carbs?.let { put("carbs", it.roundToInt()) }
    values.fat?.let { put("fat", it.roundToInt()) }
}
