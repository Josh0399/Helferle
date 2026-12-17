package dev.josh.helferle.feature.food.label

import dev.josh.helferle.feature.food.domain.FoodUnit
import kotlin.math.roundToInt

private const val MAX_KCAL_PER_100 = 1000.0
private const val MAX_GRAMS_PER_100 = 100.0
private const val KJ_PER_KCAL = 4.184

private val PER_100 = Regex("""\b100\s*(g|ml)\b""")
private val PORTION = Regex("""portion|serving|port\.|stück""")
private val NUMBER = Regex("""(\d+(?:[.,]\d+)?)(?!\s*%)(?![\d.,])""")
private val KCAL = Regex("""(\d+(?:[.,]\d+)?)\s*kcal""")
private val KJ = Regex("""(\d{1,2}\.\d{3}|\d+(?:,\d+)?)\s*kj""")
private val KJ_KCAL_PAIR = Regex("""(\d+)\s*/\s*(\d+)""")

private val FAT = Regex("""^(fett|fat|total fat)\b""")
private val CARBS = Regex("""^(kohlenhydrat|carbohydrate|carbs)""")
private val PROTEIN = Regex("""^(eiweiß|eiweiss|eiweis|protein)""")

/**
 * Reads the values per 100 g or ml from the recognised text rows of a nutrition label (German or English). A label
 * with a second column per portion is read from the per 100 column. What is not found stays null.
 */
fun parseLabel(rows: List<String>): LabelValues {
    val lines = rows.map { it.lowercase().trim() }
    val header = lines.firstOrNull { PER_100.containsMatchIn(it) }
    val per100 = header?.let { PER_100.find(it) }
    // Only values per portion: nothing here can be trusted to be per 100.
    if (per100 == null && lines.any { PORTION.containsMatchIn(it) }) return LabelValues()
    val portion = header?.let { PORTION.find(it) }
    val column = if (per100 != null && portion != null && portion.range.first < per100.range.first) 1 else 0

    fun grams(label: Regex): Double? {
        // The name has to start the row, so "davon gesättigte Fettsäuren" and "High Protein" do not count.
        val line = lines.map { it.trimStart { char -> !char.isLetter() } }.firstOrNull { label.containsMatchIn(it) }
        return line
            ?.let { NUMBER.findAll(it).elementAtOrNull(column) }
            ?.let { number(it.groupValues[1]) }
            ?.takeIf { it <= MAX_GRAMS_PER_100 }
    }

    return LabelValues(
        kcal = energy(lines, column),
        protein = grams(PROTEIN),
        carbs = grams(CARBS),
        fat = grams(FAT),
        unit =
            when (per100?.groupValues?.get(1)) {
                "g" -> FoodUnit.G
                "ml" -> FoodUnit.ML
                else -> null
            },
    )
}

private fun energy(
    lines: List<String>,
    column: Int,
): Double? {
    // The footnote about the reference intake names 2000 kcal.
    val relevant = lines.filterNot { "referen" in it || "2000 kcal" in it || "2.000 kcal" in it }
    val kcal =
        relevant.flatMap { line -> KCAL.findAll(line).map { number(it.groupValues[1]) } }.ifEmpty {
            relevant
                .filter { "kj/kcal" in it.replace(" ", "") }
                .flatMap { line -> KJ_KCAL_PAIR.findAll(line).map { number(it.groupValues[2]) } }
        }
    val value =
        if (kcal.isNotEmpty()) {
            kcal.getOrNull(column)
        } else {
            val kj = relevant.flatMap { line -> KJ.findAll(line).map { thousands(it.groupValues[1]) } }
            kj.getOrNull(column)?.let { (it / KJ_PER_KCAL).roundToInt().toDouble() }
        }
    return value?.takeIf { it <= MAX_KCAL_PER_100 }
}

private fun number(text: String): Double = text.replace(',', '.').toDouble()

private fun thousands(text: String): Double = number(text.replace(".", ""))
