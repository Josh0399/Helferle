package dev.josh.helferle.feature.food.label

import dev.josh.helferle.feature.food.domain.FoodUnit

/** What could be read off a nutrition label, per 100 g or ml. Null means not found, which is not the same as 0. */
data class LabelValues(
    val kcal: Double? = null,
    val protein: Double? = null,
    val carbs: Double? = null,
    val fat: Double? = null,
    val unit: FoodUnit? = null,
) {
    val complete: Boolean get() = kcal != null && protein != null && carbs != null && fat != null

    val empty: Boolean get() = kcal == null && protein == null && carbs == null && fat == null

    /** Keeps what is here and takes only the gaps from [other]. */
    fun filledFrom(other: LabelValues) =
        LabelValues(
            kcal ?: other.kcal,
            protein ?: other.protein,
            carbs ?: other.carbs,
            fat ?: other.fat,
            unit ?: other.unit,
        )
}
