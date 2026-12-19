package dev.josh.helferle.feature.food.catalog

import dev.josh.helferle.feature.cookbook.ui.IngredientSuggester
import dev.josh.helferle.feature.cookbook.ui.IngredientSuggestion
import dev.josh.helferle.feature.food.domain.Food
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodValues
import kotlin.math.roundToInt

private const val MAX_OWN = 4
private const val MAX_TOTAL = 8
private const val MIN_QUERY = 2

/** Own foods first, then the BLS basic foods, for the ingredient rows of the recipe editor. */
class FoodIngredientSuggester(
    private val ownFoods: suspend () -> List<Food>,
    private val catalog: suspend () -> BlsCatalog,
) : IngredientSuggester {
    override suspend fun suggest(query: String): List<IngredientSuggestion> {
        val tokens = BlsCatalog.fold(query).split(' ').filter { it.isNotEmpty() }
        if (query.trim().length < MIN_QUERY || tokens.isEmpty()) return emptyList()
        val own =
            ownFoods()
                .filter { food -> BlsCatalog.fold(food.draft.name).let { name -> tokens.all { it in name } } }
                .sortedBy { it.draft.name.length }
                .take(MAX_OWN)
                .map { IngredientSuggestion(it.draft.name, hint(it.draft.per100, it.draft.unit)) }
        val basic =
            catalog()
                .search(query, MAX_TOTAL)
                .map { IngredientSuggestion(it.name, hint(it.per100, FoodUnit.G)) }
        return (own + basic).distinctBy { it.name.lowercase() }.take(MAX_TOTAL)
    }

    private fun hint(
        values: FoodValues,
        unit: FoodUnit,
    ): String {
        val per = if (unit == FoodUnit.G) "100 g" else "100 ml"
        val macros =
            listOfNotNull(
                values.protein?.let { "P ${it.roundToInt()}" },
                values.carbs?.let { "C ${it.roundToInt()}" },
                values.fat?.let { "F ${it.roundToInt()}" },
            ).joinToString(" ")
        return "${values.kcal.roundToInt()} kcal${if (macros.isEmpty()) "" else " · $macros"} / $per"
    }
}
