package dev.josh.helferle.feature.food.label

import dev.josh.helferle.feature.food.domain.FoodUnit
import kotlin.math.abs

private const val MIN_KCAL_TOLERANCE = 50.0
private const val KCAL_TOLERANCE = 0.25

/** What could be read off a nutrition label, per 100 g or ml. Null means not found, which is not the same as 0. */
data class LabelValues(
    val kcal: Double? = null,
    val protein: Double? = null,
    val carbs: Double? = null,
    val fat: Double? = null,
    val unit: FoodUnit? = null,
    /** A value had to be repaired while reading it. */
    val repaired: Boolean = false,
) {
    /**
     * Whether a value is probably misread: it was repaired, or the macros do not fit the calories
     * (4 kcal per gram of protein and carbs, 9 per gram of fat).
     */
    val suspicious: Boolean
        get() {
            if (repaired) return true
            if (kcal == null || protein == null || carbs == null || fat == null) return false
            val expected = 4 * protein + 4 * carbs + 9 * fat
            return abs(expected - kcal) > maxOf(MIN_KCAL_TOLERANCE, kcal * KCAL_TOLERANCE)
        }

    val complete: Boolean get() = kcal != null && protein != null && carbs != null && fat != null

    val empty: Boolean get() = kcal == null && protein == null && carbs == null && fat == null

    /** Keeps what is here and takes only the gaps from [other]. */
    fun filledFrom(other: LabelValues): LabelValues {
        val tookAny =
            (kcal == null && other.kcal != null) ||
                (protein == null && other.protein != null) ||
                (carbs == null && other.carbs != null) ||
                (fat == null && other.fat != null)
        return LabelValues(
            kcal ?: other.kcal,
            protein ?: other.protein,
            carbs ?: other.carbs,
            fat ?: other.fat,
            unit ?: other.unit,
            // A doubtful value stays doubtful when it moves over.
            repaired || (tookAny && other.suspicious),
        )
    }
}
