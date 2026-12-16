package dev.josh.helferle.feature.cookbook.ai

import dev.josh.helferle.core.ai.ActionHandler
import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.actionHandler
import dev.josh.helferle.core.ai.agentTool
import dev.josh.helferle.core.ai.flag
import dev.josh.helferle.core.ai.objectSchema
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.proposedAction
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.SERVINGS_RANGE
import dev.josh.helferle.feature.cookbook.domain.shoppingNeeds
import dev.josh.helferle.feature.cookbook.domain.validated
import dev.josh.helferle.feature.shopping.ai.toAddedItem
import dev.josh.helferle.feature.shopping.ai.toJson
import dev.josh.helferle.feature.shopping.domain.Addition
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.domain.cleanName
import dev.josh.helferle.feature.shopping.domain.planAdditions
import dev.josh.helferle.feature.shopping.domain.sameName
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val MAX_LISTED = 100
private const val MAX_SAVED = 20

private const val SAVE = "recipe_save"
private const val UPDATE = "recipe_update"
private const val DELETE = "recipe_delete"
private const val TO_SHOPPING = "recipe_to_shopping"

/**
 * What the AI can do with recipes. Everything goes through [CookbookUseCases] and [ShoppingUseCases] (ADR 0005).
 * Nothing permanent is offered (ADR 0006).
 */
class CookbookAgentTools(
    private val cookbook: CookbookUseCases,
    private val shopping: ShoppingUseCases,
) {
    val tools: List<AgentTool> =
        listOf(listTool(), readTool(), saveTool(), updateTool(), deleteTool(), toShoppingTool())

    val handlers: List<ActionHandler> = listOf(saveHandler(), updateHandler(), deleteHandler(), toShoppingHandler())

    val instructions =
        "Cookbook: recipes are saved with recipe_save, never as todos. Several new recipes go into a single " +
            "recipe_save call. Give every ingredient its amount and unit, keep steps short, and fill in kcal, " +
            "protein, carbs and fat per portion as your estimate; tell the user that they are estimates. To put " +
            "the ingredients of a saved recipe on a shopping list, use recipe_to_shopping: it scales them and " +
            "adds up what is already on the list."

    private suspend fun all(): List<Recipe> = cookbook.observeRecipes().first()

    private suspend fun find(id: String?): Recipe? = all().firstOrNull { it.id == id }

    private suspend fun require(id: String?): Recipe =
        requireNotNull(find(id)) { "This recipe does not exist any more" }

    // Tools ------------------------------------------------------------------

    private fun listTool() =
        agentTool(
            name = "recipe_list",
            description = "Lists the saved recipes with their ids, portions, minutes and kcal per portion.",
            strict = false,
            properties = { property("query", "string", "Only recipes whose name or ingredients contain this text.") },
        ) { input ->
            val query = input.text("query")?.trim().orEmpty()
            val matches =
                all().filter { recipe ->
                    recipe.name.contains(query, ignoreCase = true) ||
                        recipe.ingredients.any { it.name.contains(query, ignoreCase = true) }
                }
            ToolOutcome.Data(
                buildJsonObject {
                    put("total", matches.size)
                    putJsonArray("recipes") {
                        matches.take(MAX_LISTED).forEach { recipe ->
                            addJsonObject {
                                put("id", recipe.id)
                                put("name", recipe.name)
                                put("servings", recipe.servings)
                                recipe.minutes?.let { put("minutes", it) }
                                recipe.nutrition.kcal?.let { put("kcal", it) }
                            }
                        }
                    }
                },
            )
        }

    private fun readTool() =
        agentTool(
            name = "recipe_read",
            description = "One recipe in full: ingredients, steps and nutrition per portion.",
            required = listOf("id"),
            strict = false,
            properties = { property("id", "string", "Id from recipe_list.") },
        ) { input ->
            val recipe = find(input.text("id")) ?: return@agentTool unknownId()
            ToolOutcome.Data(recipe.toDraft().toJson())
        }

    // One change for all of them, so a week of recipes is one card with one Undo and fits the limit of changes.
    private fun saveTool() =
        agentTool(
            name = SAVE,
            description = "Saves new recipes in the cookbook, at most $MAX_SAVED in one call.",
            required = listOf("recipes"),
            strict = false,
            properties = {
                putJsonObject("recipes") {
                    put("type", "array")
                    put("items", objectSchema(required = listOf("name", "ingredients", "steps")) { recipeProperties() })
                }
            },
        ) { input ->
            val drafts = drafts(input)
            if (drafts.isEmpty() || drafts.size > MAX_SAVED) {
                return@agentTool ToolOutcome.Error("Give between 1 and $MAX_SAVED recipes")
            }
            val existing = all()
            val taken = drafts.filter { draft -> existing.any { sameName(it.name, draft.name) } }.map { it.name }
            if (taken.isNotEmpty()) {
                return@agentTool ToolOutcome.Error(
                    "Nothing saved. Recipes with these names already exist: ${taken.joinToString(", ")}. " +
                        "Use recipe_update to change one, or choose other names.",
                )
            }
            if (drafts.distinctBy { it.name.lowercase() }.size != drafts.size) {
                return@agentTool ToolOutcome.Error("Nothing saved. A name is in the call twice.")
            }
            val names = drafts.joinToString(", ") { it.name }
            val summary = if (drafts.size == 1) "Save recipe \"$names\"" else "Save ${drafts.size} recipes: $names"
            proposedAction(SAVE, input, summary)
        }

    private fun updateTool() =
        agentTool(
            name = UPDATE,
            description =
                "Changes a saved recipe. Send only the fields that change. Ingredients and steps are replaced as " +
                    "a whole, so send the complete list.",
            required = listOf("id"),
            strict = false,
            properties = {
                property("id", "string", "Id from recipe_list.")
                recipeProperties()
            },
        ) { input ->
            val recipe = find(input.text("id")) ?: return@agentTool unknownId()
            val draft = draft(input, base = recipe.toDraft())
            val newName = if (draft.name != recipe.name) " → \"${draft.name}\"" else ""
            proposedAction(UPDATE, input, "Change recipe \"${recipe.name}\"$newName")
        }

    private fun deleteTool() =
        agentTool(
            name = DELETE,
            description = "Moves one recipe to the trash. The user can restore it.",
            required = listOf("id"),
            strict = false,
            properties = { property("id", "string", "Id from recipe_list.") },
        ) { input ->
            val recipe = find(input.text("id")) ?: return@agentTool unknownId()
            proposedAction(DELETE, input, "Delete recipe \"${recipe.name}\"")
        }

    private fun toShoppingTool() =
        agentTool(
            name = TO_SHOPPING,
            description =
                "Puts the ingredients of one saved recipe on a shopping list, scaled to the portions. A list that " +
                    "does not exist yet is created.",
            required = listOf("id", "list"),
            strict = false,
            properties = {
                property("id", "string", "Id from recipe_list.")
                property("list", "string", "Name of the shopping list.")
                property("servings", "integer", "For how many portions. Leave out for the recipe's own.")
            },
        ) { input ->
            val recipe = find(input.text("id")) ?: return@agentTool unknownId()
            val listName = cleanName(input.text("list").orEmpty())
            if (listName.isEmpty()) return@agentTool ToolOutcome.Error("list is missing")
            val servings = servings(input, recipe)
            val list = listNamed(listName)
            val onList = list?.let { shopping.observeItems(it.id).first() }.orEmpty()
            val plan = planAdditions(recipe.shoppingNeeds(servings), onList)
            val changed = plan.filter { it is Addition.New || it is Addition.Raise }.map { it.name }.distinct()
            val unclear = plan.filterIsInstance<Addition.CheckAmount>().map { it.name }.distinct()
            val check =
                if (unclear.isEmpty()) "" else ". Check the amount yourself (other unit): ${unclear.joinToString(", ")}"
            if (changed.isEmpty()) return@agentTool ToolOutcome.Error("There is nothing to add$check")
            val target = list?.name ?: "new list $listName"
            proposedAction(
                TO_SHOPPING,
                input,
                "Put \"${recipe.name}\" ($servings portions) on $target: ${changed.joinToString(", ")}$check",
            )
        }

    // Handlers ---------------------------------------------------------------

    private fun saveHandler() =
        actionHandler(
            type = SAVE,
            apply = { payload ->
                // All are checked before the first is written, so a card never applies only half.
                val ids = drafts(payload).map { cookbook.add(it) }
                buildJsonObject { putJsonArray("ids") { ids.forEach { add(it) } } }
            },
            undo = { _, undoData ->
                (undoData["ids"] as JsonArray).forEach { element ->
                    cookbook.delete((element as JsonPrimitive).content)
                }
            },
        )

    private fun updateHandler() =
        actionHandler(
            type = UPDATE,
            apply = { payload ->
                // Merged now, so edits made between proposal and confirmation are kept.
                val recipe = require(payload.text("id"))
                cookbook.update(recipe.id, draft(payload, base = recipe.toDraft()))
                recipe.toDraft().toJson()
            },
            undo = { payload, undoData ->
                // From an empty base: a field that was not set before must be empty again.
                cookbook.update(require(payload.text("id")).id, draft(undoData, base = RecipeDraft(name = "")))
            },
        )

    private fun deleteHandler() =
        actionHandler(
            type = DELETE,
            apply = { payload ->
                cookbook.delete(require(payload.text("id")).id)
                buildJsonObject { }
            },
            undo = { payload, _ -> cookbook.restore(payload.text("id")!!) },
        )

    private fun toShoppingHandler() =
        actionHandler(
            type = TO_SHOPPING,
            apply = { payload ->
                val recipe = require(payload.text("id"))
                val name = cleanName(payload.text("list").orEmpty())
                val existing = listNamed(name)
                val listId = existing?.id ?: shopping.addList(name)
                val added = shopping.addToList(listId, recipe.shoppingNeeds(servings(payload, recipe)))
                buildJsonObject {
                    put("list_id", listId)
                    put("created_list", existing == null)
                    putJsonArray("added") { added.forEach { add(toJson(it)) } }
                }
            },
            undo = { _, undoData ->
                val listId = undoData.text("list_id")!!
                shopping.addToList.undo(listId, (undoData["added"] as JsonArray).map { toAddedItem(it as JsonObject) })
                if (undoData.flag("created_list") == true) shopping.deleteList(listId)
            },
        )

    private suspend fun listNamed(name: String) =
        shopping.observeLists().first().firstOrNull { sameName(it.name, name) }
}

private fun servings(
    input: JsonObject,
    recipe: Recipe,
): Int {
    val servings = input.wholeNumber("servings") ?: recipe.servings
    require(
        servings in SERVINGS_RANGE,
    ) { "Portions must be between ${SERVINGS_RANGE.first} and ${SERVINGS_RANGE.last}" }
    return servings
}

/** The recipes of a save call, checked by the same rules as the editor. */
private fun drafts(input: JsonObject): List<RecipeDraft> =
    (input["recipes"] as? JsonArray).orEmpty().map { draft(it as JsonObject, base = RecipeDraft(name = "")) }

private fun unknownId() = ToolOutcome.Error("No recipe with this id. Call recipe_list to get the ids.")
