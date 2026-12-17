package dev.josh.helferle.feature.cookbook.domain

import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.WantedItem
import kotlin.math.ceil
import kotlin.math.roundToLong

private const val THOUSANDTHS = 1000.0

/** What has to be bought to cook this recipe for [servings] portions, one entry per ingredient. */
fun Recipe.shoppingNeeds(servings: Int): List<WantedItem> =
    ingredients.map { ingredient ->
        val unit = ingredient.unit.shoppingUnit
        val amount = ingredient.amount
        if (unit == null || amount == null) {
            WantedItem(ingredient.name)
        } else {
            WantedItem(ingredient.name, buyable(amount * servings / this.servings, unit), unit)
        }
    }

/** Null for spoons and pinches: nobody buys two tablespoons of oil. */
private val RecipeUnit.shoppingUnit: ShoppingUnit?
    get() =
        when (this) {
            RecipeUnit.G -> ShoppingUnit.G
            RecipeUnit.KG -> ShoppingUnit.KG
            RecipeUnit.ML -> ShoppingUnit.ML
            RecipeUnit.L -> ShoppingUnit.L
            RecipeUnit.PCS -> ShoppingUnit.PCS
            RecipeUnit.PACK -> ShoppingUnit.PACK
            RecipeUnit.TABLESPOON, RecipeUnit.TEASPOON, RecipeUnit.PINCH -> null
        }

/** Rounded to thousandths first, so float noise like 3.0000000001 eggs does not become 4. */
private fun buyable(
    amount: Double,
    unit: ShoppingUnit,
): Double {
    val clean = ((amount * THOUSANDTHS).roundToLong() / THOUSANDTHS).coerceAtLeast(1 / THOUSANDTHS)
    return when (unit) {
        ShoppingUnit.KG, ShoppingUnit.L -> clean
        ShoppingUnit.G, ShoppingUnit.ML, ShoppingUnit.PCS, ShoppingUnit.PACK -> ceil(clean)
    }
}
