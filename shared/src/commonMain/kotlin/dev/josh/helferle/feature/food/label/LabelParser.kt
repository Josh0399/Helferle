package dev.josh.helferle.feature.food.label

import dev.josh.helferle.feature.food.domain.FoodUnit
import kotlin.math.roundToInt

private const val MAX_KCAL_PER_100 = 1000.0
private const val MAX_GRAMS_PER_100 = 100.0
private const val KJ_PER_KCAL = 4.184

private val PER_100 = Regex("""\b100\s*(g|ml)r?\b""")
private val PORTION = Regex("""portion|serving|port\.|stück""")
private val NUMBER = Regex("""(\d+(?:[.,]\d+)?)(?!\s*%)(?![\d.,])""")

// Without its unit, a number in the row may be a percentage or belong to the row next to it.
private val GRAMS = Regex("""(\d+(?:[.,]\d+)?)\s*g(?!\p{L})""")
private val UNIT_IN_NAME = Regex("""\(\s*[g9]\s*\)""")
private val REFERENCE_KCAL = Regex("""2[\s.]?000\s*kcal""")
private val KCAL = Regex("""(\d+(?:[.,]\d+)?)\s*kcal""")
private val KJ = Regex("""((?<![\d.,])\d{1,2}[.\s   ]\d{3}|\d+(?:,\d+)?)\s*kj""")
private val AMOUNT = Regex("""(\d+(?:[.,]\d+)?)\s*(?:g|ml)r?(?!\p{L})""")
private val OTHER_COLUMN = Regex("""\b(?:pro|je|per)\s*\(?\s*(?!100\s*(?:g|ml))\d+(?:[.,]\d+)?\s*(?:g|ml)(?!\p{L})""")

// How many lines above and below the per 100 header can still belong to the head of the table.
private const val HEADER_REACH = 2
private val KJ_KCAL_PAIR = Regex("""(\d+)\s*/\s*(\d+)""")

// "<0,1 g" is how a label says "practically none".
private val LESS_THAN = Regex("""<\s*\d+(?:[.,]\d+)?""")

// A zero is often recognised as the letter o.
private val LETTER_ZERO = Regex("""(?<![\p{L}\d.,])o(?=\s*[g9](?![\p{L}\d]))""")

// The unit g is often recognised as a 9: on its own ("3,5 9"), or stuck to the number ("3,59", "39").
private val LOOSE_NINE = Regex("""(?<=\d)\s+9(?=\s|$)""")
private val GLUED_NINE = Regex("""(?<![\d.,])(\d+[.,]\d|\d{1,2})9(?=\s|$)(?!\s*g)""")

private val FAT = Regex("""^(fett|fat|total fat)\b""")
private val CARBS = Regex("""^(kohlenhydrat|carbohydrate|carbs)""")
private val PROTEIN = Regex("""^(eiweiß|eiweiss|eiweis|eiwel|protein)""")

/**
 * Reads the values per 100 g or ml from the recognised text rows of a nutrition label (German or English). A label
 * with a second column per portion is read from the per 100 column. What is not found stays null.
 */
fun parseLabel(rows: List<String>): LabelValues {
    val lines = rows.map { it.lowercase().trim() }

    fun namesAnotherColumn(line: String) = PORTION.containsMatchIn(line) || OTHER_COLUMN.containsMatchIn(line)

    val firstValueRow =
        lines
            .indexOfFirst { "referen" !in it && (KCAL.containsMatchIn(it) || KJ.containsMatchIn(it)) }
            .takeIf { it >= 0 } ?: lines.size
    // The closest one above the values: the ingredients may mention 100 g too.
    val headerIndex =
        lines.take(firstValueRow).indexOfLast { PER_100.containsMatchIn(it) }.takeIf { it >= 0 }
            ?: lines.indexOfFirst { PER_100.containsMatchIn(it) }
    val header = lines.getOrNull(headerIndex)
    val per100 = header?.let { PER_100.find(it) }
    // Only values for some other amount: nothing here can be trusted to be per 100.
    if (header == null || per100 == null) {
        if (lines.any(::namesAnotherColumn)) return LabelValues()
    }

    var twoColumns = false
    var column = 0
    if (header != null && per100 != null) {
        val amounts = AMOUNT.findAll(header).filter { number(it.groupValues[1]) != 100.0 }.toList()
        val portions = PORTION.findAll(header).toList()
        twoColumns = amounts.isNotEmpty() || portions.isNotEmpty()
        val amountsBefore = amounts.count { it.range.first < per100.range.first }
        if (amountsBefore > 1) return LabelValues()
        if (amountsBefore == 1 || portions.any { it.range.first < per100.range.first }) column = 1
        // A head over two rows: there is another column, but not on which side.
        if (!twoColumns) {
            val near = maxOf(headerIndex - HEADER_REACH, 0) until minOf(headerIndex + HEADER_REACH + 1, firstValueRow)
            if (near.any { it != headerIndex && namesAnotherColumn(lines[it]) }) return LabelValues()
        }
    }

    var repaired = false

    fun grams(label: Regex): Double? {
        // The name has to start the row, so "davon gesättigte Fettsäuren" and "High Protein" do not count.
        val found =
            lines.map { it.trimStart { char -> !char.isLetter() } }.firstOrNull { label.containsMatchIn(it) }
                ?: return null
        val unitInName = UNIT_IN_NAME.containsMatchIn(found)
        var line = found.replace(UNIT_IN_NAME, " ").replace(LESS_THAN, "0").replace(LETTER_ZERO, "0")
        if (!unitInName) line = line.replace(LOOSE_NINE, " g")
        // With the unit in the name of the row, "19" is just 19.
        if (!unitInName && GLUED_NINE.containsMatchIn(line)) {
            line = line.replace(GLUED_NINE, "$1 g")
            repaired = true
        }
        val values = (if (unitInName) NUMBER else GRAMS).findAll(line).toList()
        // A value is missing, so there is no telling which column the other one belongs to.
        if (twoColumns && values.size < 2) return null
        return values
            .getOrNull(column)
            ?.let { number(it.groupValues[1]) }
            ?.takeIf { it <= MAX_GRAMS_PER_100 }
    }

    val protein = grams(PROTEIN)
    val carbs = grams(CARBS)
    val fat = grams(FAT)
    return LabelValues(
        kcal = energy(lines, column, twoColumns),
        protein = protein,
        carbs = carbs,
        fat = fat,
        repaired = repaired,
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
    twoColumns: Boolean,
): Double? {
    fun List<Double>.inColumn() = if (twoColumns && size < 2) null else getOrNull(column)

    // The footnote about the reference intake names 2000 kcal.
    val relevant = lines.filterNot { "referen" in it || REFERENCE_KCAL.containsMatchIn(it) }
    val kcal =
        relevant.flatMap { line -> KCAL.findAll(line).map { number(it.groupValues[1]) } }.ifEmpty {
            relevant
                .filter { "kj/kcal" in it.replace(" ", "") }
                .flatMap { line -> KJ_KCAL_PAIR.findAll(line).map { number(it.groupValues[2]) } }
        }
    val value =
        if (kcal.isNotEmpty()) {
            kcal.inColumn()
        } else {
            val kj = relevant.flatMap { line -> KJ.findAll(line).map { thousands(it.groupValues[1]) } }
            kj.inColumn()?.let { (it / KJ_PER_KCAL).roundToInt().toDouble() }
        }
    return value?.takeIf { it <= MAX_KCAL_PER_100 }
}

private fun number(text: String): Double = text.replace(',', '.').toDouble()

private fun thousands(text: String): Double = number(text.filter { it.isDigit() || it == ',' })
