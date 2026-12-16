package dev.josh.helferle.feature.cookbook.domain

import dev.josh.helferle.feature.shopping.domain.formatAmount
import kotlin.math.roundToLong

private const val SMALL_PER_BIG = 1000.0
private const val WHOLE_FROM = 10.0
private const val TENTHS = 10.0
private const val HUNDREDTHS = 100.0
private const val QUARTERS = 4.0

/**
 * The amount of [ingredient] as it is shown when the recipe for [from] portions is cooked for [to] portions,
 * for example "750 g" or "1.5 kg". Empty for an ingredient without an amount. For display only.
 */
fun scaledAmount(
    ingredient: Ingredient,
    from: Int,
    to: Int,
): String {
    val amount = ingredient.amount ?: return ""
    val scaled = amount * to / from
    return when (ingredient.unit) {
        RecipeUnit.G -> metric(scaled, RecipeUnit.G, RecipeUnit.KG)
        RecipeUnit.KG -> metric(scaled * SMALL_PER_BIG, RecipeUnit.G, RecipeUnit.KG)
        RecipeUnit.ML -> metric(scaled, RecipeUnit.ML, RecipeUnit.L)
        RecipeUnit.L -> metric(scaled * SMALL_PER_BIG, RecipeUnit.ML, RecipeUnit.L)
        else -> "${formatAmount(toQuarters(scaled))} ${ingredient.unit.label}"
    }
}

/** [value] is in the [small] unit. From 1000 on it is shown in the [big] one. */
private fun metric(
    value: Double,
    small: RecipeUnit,
    big: RecipeUnit,
): String {
    val rounded = if (value >= WHOLE_FROM) value.roundToLong().toDouble() else (value * TENTHS).roundToLong() / TENTHS
    if (rounded < SMALL_PER_BIG) return "${formatAmount(rounded)} ${small.label}"
    val inBig = (rounded / SMALL_PER_BIG * HUNDREDTHS).roundToLong() / HUNDREDTHS
    return "${formatAmount(inBig)} ${big.label}"
}

/** Nobody measures 1.3333 eggs. Counted and spooned things go in quarters, and never down to nothing. */
private fun toQuarters(value: Double): Double =
    ((value * QUARTERS).roundToLong() / QUARTERS).coerceAtLeast(1 / QUARTERS)
