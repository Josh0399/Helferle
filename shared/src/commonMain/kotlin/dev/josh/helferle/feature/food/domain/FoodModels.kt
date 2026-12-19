package dev.josh.helferle.feature.food.domain

import dev.josh.helferle.feature.shopping.domain.cleanName
import kotlinx.datetime.LocalDate

enum class Meal(
    val code: String,
    val label: String,
) {
    BREAKFAST("breakfast", "Breakfast"),
    LUNCH("lunch", "Lunch"),
    DINNER("dinner", "Dinner"),
    SNACK("snack", "Snacks"),
    ;

    companion object {
        fun fromCode(code: String): Meal = entries.firstOrNull { it.code == code } ?: SNACK
    }
}

enum class FoodUnit(
    val code: String,
    val label: String,
) {
    G("g", "g"),
    ML("ml", "ml"),
    PORTION("portion", "portion"),
    ;

    companion object {
        fun fromCode(code: String): FoodUnit = entries.firstOrNull { it.code == code } ?: PORTION
    }
}

/** Calories and macros in grams. A macro that is null is unknown, which is not the same as 0. */
data class FoodValues(
    val kcal: Double,
    val protein: Double? = null,
    val carbs: Double? = null,
    val fat: Double? = null,
) {
    operator fun times(factor: Double) =
        FoodValues(kcal * factor, protein?.times(factor), carbs?.times(factor), fat?.times(factor))

    operator fun plus(other: FoodValues) =
        FoodValues(
            kcal + other.kcal,
            sum(protein, other.protein),
            sum(carbs, other.carbs),
            sum(fat, other.fat),
        )

    private fun sum(
        first: Double?,
        second: Double?,
    ): Double? = if (first == null && second == null) null else (first ?: 0.0) + (second ?: 0.0)
}

data class Food(
    val id: String,
    val draft: FoodDraft,
)

/** What can be edited on a food. [per100] is for 100 g or 100 ml, depending on [unit]. */
data class FoodDraft(
    val name: String,
    val per100: FoodValues,
    val unit: FoodUnit = FoodUnit.G,
    val brand: String? = null,
    /** For example "Slice", together with [servingAmount] in [unit]. */
    val servingName: String? = null,
    val servingAmount: Double? = null,
    /** The product's EAN or UPC, so scanning it finds this food without a lookup (ADR 0036). */
    val barcode: String? = null,
) {
    fun valuesFor(amount: Double): FoodValues = per100 * (amount / 100)
}

enum class SourceType(
    val code: String,
) {
    FOOD("food"),
    RECIPE("recipe"),
    ;

    companion object {
        fun fromCode(code: String?): SourceType? = entries.firstOrNull { it.code == code }
    }
}

data class FoodSource(
    val type: SourceType,
    val id: String,
)

/** One logged line. [values] are for the whole [amount] and belong to the entry (ADR 0034). */
data class EntryDraft(
    val day: LocalDate,
    val meal: Meal,
    val name: String,
    val amount: Double,
    val unit: FoodUnit,
    val values: FoodValues,
    val source: FoodSource? = null,
    val estimated: Boolean = false,
)

data class FoodEntry(
    val id: String,
    val draft: EntryDraft,
)

/** Daily goals. Every one is optional. */
data class Goals(
    val kcal: Int? = null,
    val protein: Int? = null,
    val carbs: Int? = null,
    val fat: Int? = null,
)

const val MAX_AMOUNT = 100_000.0

/** EAN-8, UPC-A, EAN-13 and ITF-14 are 8 to 14 digits. */
val BARCODE_LENGTHS = 8..14
const val MAX_KCAL = 100_000.0

private fun FoodValues.check() {
    val all = listOfNotNull(kcal, protein, carbs, fat)
    require(all.all { it.isFinite() && it >= 0 }) { "Calories and macros cannot be negative" }
    require(all.all { it <= MAX_KCAL }) { "These values are too large" }
}

private fun checkAmount(amount: Double) {
    require(amount.isFinite() && amount > 0) { "The amount must be more than 0" }
    require(amount <= MAX_AMOUNT) { "This amount is too large" }
}

fun FoodDraft.validated(): FoodDraft {
    val cleanTitle = cleanName(name)
    require(cleanTitle.isNotEmpty()) { "A food needs a name" }
    require(unit != FoodUnit.PORTION) { "A food is measured in g or ml" }
    per100.check()
    servingAmount?.let(::checkAmount)
    return copy(
        name = cleanTitle,
        brand = brand?.let(::cleanName)?.ifEmpty { null },
        servingName = servingName?.let(::cleanName)?.ifEmpty { null }.takeIf { servingAmount != null },
        barcode = barcode?.trim()?.takeIf { it.length in BARCODE_LENGTHS && it.all(Char::isDigit) },
    )
}

fun EntryDraft.validated(): EntryDraft {
    val cleanTitle = cleanName(name)
    require(cleanTitle.isNotEmpty()) { "An entry needs a name" }
    checkAmount(amount)
    values.check()
    return copy(name = cleanTitle)
}

/** Energy per gram, as on every label: protein and carbs 4 kcal, fat 9 kcal. */
const val KCAL_PER_G_PROTEIN_OR_CARBS = 4
const val KCAL_PER_G_FAT = 9

fun macroKcal(
    protein: Int,
    carbs: Int,
    fat: Int,
): Int = protein * KCAL_PER_G_PROTEIN_OR_CARBS + carbs * KCAL_PER_G_PROTEIN_OR_CARBS + fat * KCAL_PER_G_FAT

/**
 * The calories that the three macro goals add up to, or null if one of them is missing. With a missing macro
 * the sum would be too low to be a daily goal, so then the calories stay what the user typed.
 */
fun Goals.kcalFromMacros(): Int? =
    if (protein != null && carbs != null && fat != null) macroKcal(protein, carbs, fat) else null

/** Checks the goals. With all three macros set, the calories follow from them (ADR 0038). */
fun Goals.validated(): Goals {
    require(listOfNotNull(kcal, protein, carbs, fat).all { it > 0 }) { "A goal must be more than 0" }
    val derived = kcalFromMacros()
    require(derived == null || derived <= MAX_KCAL) { "These values are too large" }
    return if (derived == null) this else copy(kcal = derived)
}
