package dev.josh.helferle.feature.shopping.receipt

import dev.josh.helferle.feature.shopping.price.PriceUnit
import kotlinx.datetime.LocalDate

private const val CENTS = 100
private const val CENTURY = 2000
private const val MAX_YEAR = 2100

private const val MONEY = "-?\\d{1,5},\\d{2}"

// "zu zahlen        77,17"
private val TOTAL = Regex("^[z2]u zahlen\\s+($MONEY)", RegexOption.IGNORE_CASE)

// "Broccoli      1,59 x   2    3,18 A". The OCR sometimes doubles the x ("x x 2"), drops the count
// ("1,49 X 2,98") or puts junk after the x ("x NN 2"), so the count is optional and checked against the sum.
private val MULTI =
    Regex(
        "^(.+?)\\s+(\\d{1,5},\\d{2})\\s*[xX×>]+(?:\\s*[xX×>]+)*\\D{0,4}?\\s*(\\d{1,3})?\\s*(\\d{1,5},\\d{2})\\s*[AB]?$",
    )

// "Bananen Fairtrade   1,27 A"
private val SINGLE = Regex("^(.+?)\\s+($MONEY)\\s*[AB]?$")

// "0,752 kg x 1,69   EUR/kg" (belongs to the line above)
private val WEIGHT =
    Regex("^(\\d{1,3},\\d{3})\\s*k[gqe9]\\s*[xX]\\s*(\\d{1,5},\\d{2})\\s*EUR\\s*/\\s*k[gq9]$", RegexOption.IGNORE_CASE)

// "-6 x   0,25" (detail of a deposit return, nothing to store)
private val COUNT_DETAIL = Regex("^-?\\d+\\s*[xX×]\\s*\\d{1,5},\\d{2}$")

// "Lidl Plus Rabatt  -0,20", "Preisvorteil -0,50", "Rabattaktion ..." (lowers the line above). Any row that ends
// in a negative amount counts, so a misread "Preisorteil" still lowers the line above.
private val DISCOUNT = Regex("^(.*?)\\s+(-\\d{1,5},\\d{2})\\s*[AB]?$")

// "05.10.26 11:49" or "05.10.2026 11:49". The recogniser sometimes adds a space: "24.11. 26 10: 56"
private val DATE_TIME = Regex("(\\d{2})\\.(\\d{2})\\.\\s*(\\d{2}|\\d{4})\\s+\\d{1,2}\\s*:\\s*\\d{2}")

// "70193 Stuttgart-West"
private val POSTAL = Regex("\\b(\\d{5})\\s+(\\p{L}[\\p{L} -]*)")

// "Einkauf getätigt in" starts the branch block at the end of the receipt
private val BRANCH_FOOTER = Regex("einkauf get", RegexOption.IGNORE_CASE)

private val AROUND_HYPHEN = Regex("\\s*-\\s*")

/**
 * Reads a Lidl Plus receipt. [rows] are the text rows of the receipt as the OCR step returns them, top to
 * bottom, one row per printed line. Everything it cannot read is skipped, so the caller must check
 * [ParsedReceipt.balanced] and show the result for review (ADR 0024, receipt import).
 *
 * Rules: a price row is `name amount tax`, a multi-buy is `1,59 x 2 3,18`, a weighed row is followed by
 * `0,752 kg x 1,69 EUR/kg`, a discount row lowers the line above it, `Pfand` rows are deposits and are not products.
 */
fun parseLidlReceipt(rows: List<String>): ParsedReceipt {
    val cleaned = rows.map(::clean).filter { it.isNotEmpty() }
    val totalAt = cleaned.indexOfFirst { TOTAL.containsMatchIn(it) }
    val itemRows = if (totalAt >= 0) cleaned.take(totalAt) else cleaned

    val lines = mutableListOf<ReceiptLine>()
    var deposit = 0

    for (row in itemRows) {
        val multi = MULTI.matchEntire(row)
        val weight = WEIGHT.matchEntire(row)
        val discount = DISCOUNT.matchEntire(row)
        val single = SINGLE.matchEntire(row)
        when {
            COUNT_DETAIL.matches(row) -> {
                Unit
            }

            weight != null -> {
                lines.lastOrNull()?.let { last ->
                    lines[lines.lastIndex] =
                        last.copy(
                            quantity = kilos(weight.groupValues[1]),
                            unit = PriceUnit.KG,
                            unitCents = cents(weight.groupValues[2]),
                        )
                }
            }

            // A deposit return ("Pfandrückgabe -2,25") is a negative amount too, but not a discount.
            discount != null && !isDeposit(discount.groupValues[1]) -> {
                lines.lastOrNull()?.let { last ->
                    lines[lines.lastIndex] =
                        last.copy(discountCents = last.discountCents - cents(discount.groupValues[2]))
                }
            }

            multi != null && !isDeposit(multi.groupValues[1]) -> {
                val unit = cents(multi.groupValues[2])
                val total = cents(multi.groupValues[4])
                val read = multi.groupValues[3].toIntOrNull()
                // The sum is what counts. A misread count is replaced by the one that fits the sum.
                val count =
                    when {
                        read != null && read * unit == total -> read
                        unit > 0 && total % unit == 0 -> total / unit
                        else -> 1
                    }
                lines +=
                    ReceiptLine(
                        multi.groupValues[1],
                        count.toDouble(),
                        PriceUnit.PIECE,
                        if (count == 1) total else unit,
                        total,
                    )
            }

            single != null -> {
                val amount = cents(single.groupValues[2])
                if (isDeposit(single.groupValues[1])) {
                    deposit += amount
                } else if (amount > 0) {
                    lines += ReceiptLine(single.groupValues[1], 1.0, PriceUnit.PIECE, amount, amount)
                }
            }
        }
    }

    val place = findPlace(cleaned)
    return ParsedReceipt(
        boughtOn = findDate(cleaned.drop(maxOf(totalAt, 0))),
        postalCode = place?.first,
        totalCents = if (totalAt >= 0) cents(TOTAL.find(cleaned[totalAt])!!.groupValues[1]) else null,
        lines = lines,
        depositCents = deposit,
        city = place?.second,
    )
}

private const val HEADER_ROWS = 8

/**
 * The postal code and city of the branch. The code is printed in the header and again in the footer, and the
 * recogniser misreads one of them now and then ("70182" for "70193"), so the code seen most often wins. On a
 * tie the footer wins, as it is the larger print.
 */
internal fun findPlace(rows: List<String>): Pair<String, String>? {
    val footerAt = rows.indexOfFirst { BRANCH_FOOTER.containsMatchIn(it) }
    val footer = if (footerAt >= 0) rows.drop(footerAt) else emptyList()
    val seen = (rows.take(HEADER_ROWS) + footer).mapNotNull { POSTAL.find(it) }
    val best =
        seen
            .groupBy { it.groupValues[1] }
            .entries
            .maxWithOrNull(compareBy({ it.value.size }, { seen.lastIndexOf(it.value.last()) }))
            ?: return null
    // A cut-off print ("Stuttgart" for "Stuttgart-West") is shorter, so the longest spelling is the whole name.
    // The recogniser also splits words ("Lein felden"): equally long spellings prefer the one with fewer spaces.
    val city =
        best.value
            .map { it.groupValues[2].trim().replace(AROUND_HYPHEN, "-") }
            .maxWith(compareBy({ it.replace(" ", "").length }, { -it.count { c -> c == ' ' } }))
    return best.key to city
}

/** "Pfand 0,25 M", "Pfandrückgabe": deposit rows, not products. */
internal fun isDeposit(name: String): Boolean = name.trim().startsWith("pfand", ignoreCase = true)

internal fun clean(row: String): String =
    row
        .replace(' ', ' ')
        .replace("€", " ")
        .replace(Regex("(\\d), (\\d{2})\\b"), "$1,$2")
        .replace(Regex("\\s+"), " ")
        .trim()

/** "1,59" or "-0,20" as cents. */
internal fun cents(text: String): Int {
    val negative = text.startsWith("-")
    val (euro, cent) = text.removePrefix("-").split(",")
    val value = euro.toInt() * CENTS + cent.toInt()
    return if (negative) -value else value
}

/** "0,752" as kilograms. */
internal fun kilos(text: String): Double = text.replace(',', '.').toDouble()

internal fun findDate(rows: List<String>): LocalDate? =
    rows.firstNotNullOfOrNull { row ->
        DATE_TIME.find(row)?.let { match ->
            val (day, month, year) = match.destructured
            val fullYear = if (year.length == 2) CENTURY + year.toInt() else year.toInt()
            if (fullYear >
                MAX_YEAR
            ) {
                null
            } else {
                runCatching { LocalDate(fullYear, month.toInt(), day.toInt()) }.getOrNull()
            }
        }
    }
