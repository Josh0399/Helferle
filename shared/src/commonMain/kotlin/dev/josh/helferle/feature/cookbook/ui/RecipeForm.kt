package dev.josh.helferle.feature.cookbook.ui

import dev.josh.helferle.feature.cookbook.domain.DEFAULT_SERVINGS
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.cookbook.domain.validated
import dev.josh.helferle.feature.shopping.domain.formatAmount
import dev.josh.helferle.feature.shopping.domain.parseQuantity

/** One ingredient row while it is being typed. [key] only identifies the row on screen. */
data class IngredientRow(
    val key: String,
    val name: String = "",
    val amount: String = "",
    val unit: RecipeUnit = RecipeUnit.G,
)

/** A recipe as text fields, so half typed input like "1," can exist. [toDraft] turns it into a recipe. */
data class RecipeForm(
    val name: String = "",
    val servings: String = DEFAULT_SERVINGS.toString(),
    val minutes: String = "",
    val kcal: String = "",
    val protein: String = "",
    val carbs: String = "",
    val fat: String = "",
    val ingredients: List<IngredientRow> = emptyList(),
    /** One step per line. */
    val steps: String = "",
) {
    /**
     * The checked recipe. Rows that were left completely empty are dropped.
     *
     * @throws IllegalArgumentException with a message for the user when something cannot be read.
     */
    fun toDraft(): RecipeDraft =
        RecipeDraft(
            name = name,
            servings = requireNotNull(servings.trim().toIntOrNull()) { "Portions must be a whole number" },
            minutes = whole(minutes, "The time"),
            steps = steps.lines(),
            nutrition =
                Nutrition(
                    kcal = whole(kcal, "Calories"),
                    protein = whole(protein, "Protein"),
                    carbs = whole(carbs, "Carbs"),
                    fat = whole(fat, "Fat"),
                ),
            ingredients =
                ingredients
                    .filterNot { it.name.isBlank() && it.amount.isBlank() }
                    .map { row ->
                        val amount =
                            row.amount.takeIf { it.isNotBlank() }?.let {
                                requireNotNull(parseQuantity(it)) { "\"$it\" is not an amount" }
                            }
                        Ingredient(row.name, amount, row.unit)
                    },
        ).validated()

    private fun whole(
        text: String,
        what: String,
    ): Int? =
        text.trim().takeIf { it.isNotEmpty() }?.let {
            requireNotNull(it.toIntOrNull()) { "$what must be a whole number" }
        }
}

fun Recipe.toForm(newKey: () -> String) = toDraft().toForm(newKey)

fun RecipeDraft.toForm(newKey: () -> String) =
    RecipeForm(
        name = name,
        servings = servings.toString(),
        minutes = minutes?.toString().orEmpty(),
        kcal = nutrition.kcal?.toString().orEmpty(),
        protein = nutrition.protein?.toString().orEmpty(),
        carbs = nutrition.carbs?.toString().orEmpty(),
        fat = nutrition.fat?.toString().orEmpty(),
        ingredients =
            ingredients.map {
                IngredientRow(newKey(), it.name, it.amount?.let(::formatAmount).orEmpty(), it.unit)
            },
        steps = steps.joinToString("\n"),
    )
