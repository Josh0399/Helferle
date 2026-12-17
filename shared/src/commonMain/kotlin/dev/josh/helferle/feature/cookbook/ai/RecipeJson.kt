package dev.josh.helferle.feature.cookbook.ai

import dev.josh.helferle.core.ai.number
import dev.josh.helferle.core.ai.objectSchema
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.cookbook.domain.validated
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.math.roundToInt

// A recipe as the model reads and writes it. The same shape is used for tool input, tool results and undo data.

private val UNIT_CODES = RecipeUnit.entries.map { it.code }

internal fun JsonObjectBuilder.recipeProperties() {
    property("name", "string", "Name of the dish.")
    property("servings", "integer", "How many portions the ingredient amounts are for.")
    property("minutes", "integer", "Time to make it.")
    property("kcal", "integer", "Calories per portion.")
    property("protein", "integer", "Grams of protein per portion.")
    property("carbs", "integer", "Grams of carbs per portion.")
    property("fat", "integer", "Grams of fat per portion.")
    putJsonObject("ingredients") {
        put("type", "array")
        put(
            "items",
            objectSchema(required = listOf("name")) {
                property("name", "string", "Ingredient without the amount.")
                property("amount", "number", "How much. Leave out for \"to taste\".")
                property("unit", "string", "tbsp is EL, tsp is TL, pinch is Prise.", UNIT_CODES)
            },
        )
    }
    putJsonObject("steps") {
        put("type", "array")
        put("description", "One short sentence or two per step, without numbering.")
        putJsonObject("items") { put("type", "string") }
    }
}

internal fun JsonObject.wholeNumber(name: String): Int? = number(name)?.roundToInt()

/** [base] with the fields of [input] applied, checked by the same rules as the editor. */
internal fun draft(
    input: JsonObject,
    base: RecipeDraft,
): RecipeDraft =
    RecipeDraft(
        name = input.text("name") ?: base.name,
        servings = input.wholeNumber("servings") ?: base.servings,
        minutes = input.wholeNumber("minutes") ?: base.minutes,
        steps =
            (input["steps"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: base.steps,
        nutrition =
            Nutrition(
                kcal = input.wholeNumber("kcal") ?: base.nutrition.kcal,
                protein = input.wholeNumber("protein") ?: base.nutrition.protein,
                carbs = input.wholeNumber("carbs") ?: base.nutrition.carbs,
                fat = input.wholeNumber("fat") ?: base.nutrition.fat,
            ),
        ingredients =
            (input["ingredients"] as? JsonArray)?.map { element ->
                val ingredient = element as JsonObject
                Ingredient(ingredient.text("name").orEmpty(), ingredient.number("amount"), unit(ingredient))
            } ?: base.ingredients,
    ).validated()

private fun unit(ingredient: JsonObject): RecipeUnit {
    val code = ingredient.text("unit") ?: return if (ingredient["amount"] == null) RecipeUnit.G else RecipeUnit.PCS
    return requireNotNull(RecipeUnit.entries.firstOrNull { it.code == code }) { "Unknown unit $code" }
}

internal fun RecipeDraft.toJson(): JsonObject =
    buildJsonObject {
        put("name", name)
        put("servings", servings)
        minutes?.let { put("minutes", it) }
        nutrition.kcal?.let { put("kcal", it) }
        nutrition.protein?.let { put("protein", it) }
        nutrition.carbs?.let { put("carbs", it) }
        nutrition.fat?.let { put("fat", it) }
        putJsonArray("ingredients") {
            ingredients.forEach { ingredient ->
                addJsonObject {
                    put("name", ingredient.name)
                    ingredient.amount?.let { put("amount", it) }
                    put("unit", ingredient.unit.code)
                }
            }
        }
        putJsonArray("steps") { steps.forEach { add(it) } }
    }
