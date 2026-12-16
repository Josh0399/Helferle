package dev.josh.helferle.feature.shopping.receipt

import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.price.PriceUnit
import kotlinx.datetime.LocalDate

private const val MONEY = "-?\\d{1,5},\\d{2}"

// What may follow an amount: the currency or a tax code ("B", "AW", "+C", "*"). The recogniser reads B as 8 or 6.
private const val TAX = "(?:\\s*(?:EUR|[+*]?\\s*(?:[A-Za-z]{1,2}|[86&])))?(?:\\s*\\*)?"

private val LIDL_TOTAL = Regex("^[z2]u zahlen\\s+$MONEY", RegexOption.IGNORE_CASE)

private val TOTAL_ROWS =
    listOf(
        Regex(
            "^(?:summe|zu zahlen|gesamtbetrag|gesamtsumme|gesamt|total)\\b\\D*($MONEY)$TAX$",
            RegexOption.IGNORE_CASE,
        ),
        // "SUMME" is big print and often misread ("SUHE", "SLME", "Sumne"), but then "EUR" follows it.
        Regex("^s[uil][a-z]{1,3}\\s+e[a-z]{1,2}\\b\\D*($MONEY)$TAX$", RegexOption.IGNORE_CASE),
    )

// "Gouda jung   2,49 B". The name needs two letters in a row, so a row of numbers is never a product.
private val ITEM = Regex("^(.*\\p{L}{2}.*?)\\s+($MONEY)$TAX$")

// "Sonnenmais   0,99 x 2   1,98 A": unit price, count and amount on the product's own row (Edeka).
private val INLINE =
    Regex("^(.*\\p{L}{2}.*?)\\s+(\\d{1,5},\\d{2})\\s*[^\\d\\s]{0,2}\\s*[xX×]\\s*(\\d{1,3})\\s+($MONEY)$TAX$")

// "2 Stk x 1,19" or "2 x 1,19 2,38", printed under (REWE) or above the product it belongs to.
private val QUANTITY =
    Regex("^(\\d{1,3})\\s*(?:stk?\\.?)?\\s*[xX×*]\\s*(\\d{1,5},\\d{2})(?:\\s+$MONEY)?$TAX$", RegexOption.IGNORE_CASE)

// "0,452 kg x 1,29 EUR/kg", sometimes with the line's amount behind it.
private val WEIGHED =
    Regex(
        "(\\d{1,3},\\d{3})\\s*k[gq9]\\s*[xX×*]\\s*(\\d{1,5},\\d{2})\\s*(?:EUR)?\\s*/\\s*k[gq9]",
        RegexOption.IGNORE_CASE,
    )

// Rows with an amount that are not products: tax table, payment, subtotals.
private val NOT_A_PRODUCT =
    Regex(
        "^(mwst|ust|steuer|netto|brutto|zwischensumme|r.ckgeld|geg|gegeben|bar|ec|girocard|visa|mastercard|" +
            "kartenzahlung|betrag|posten|[ab12]\\s*[=:]|\\d{1,2}(,\\d+)?\\s*%)\\b",
        RegexOption.IGNORE_CASE,
    )

private val PAYMENT = Regex("^(geg|gegeben|bar|girocard|kartenzahlung|r.ckgeld)\\b", RegexOption.IGNORE_CASE)

// A discount lowers the product above, also when the recogniser lost the minus sign.
private val DISCOUNT_WORD = Regex("rabatt|preisvorteil", RegexOption.IGNORE_CASE)

// Paper receipts print "1.99", and the recogniser adds spaces ("24. 18"). A date ("08.07.2024") is left alone.
private val LOOSE_AMOUNT = Regex("(\\d)(?:\\.|[.,]\\s)(\\d{2})(?![\\d.,])")

// A leading zero read as a letter: "D,25".
private val LETTER_ZERO = Regex("(^|\\s)[DO],(\\d{2})")

private val PLAIN_DATE = Regex("\\b(\\d{2})[.,]\\s?(\\d{2})[.,]\\s?(\\d{4}|\\d{2})\\b")

/**
 * Reads a receipt from its text rows. A Lidl receipt (it totals with "zu zahlen") goes to the Lidl parser,
 * anything else to the generic rules.
 */
fun parseReceipt(rows: List<String>): ParsedReceipt {
    val cleaned = rows.map(::clean)
    val chain = findChain(cleaned)
    return if ((chain == null || chain == ShopChain.LIDL) && cleaned.any { LIDL_TOTAL.containsMatchIn(it) }) {
        parseLidlReceipt(rows)
    } else {
        parseGenericReceipt(rows)
    }
}

private fun findChain(rows: List<String>): ShopChain? =
    listOf(ShopChain.REWE, ShopChain.LIDL).firstOrNull { chain ->
        val word = Regex("\\b${chain.label}\\b", RegexOption.IGNORE_CASE)
        rows.any { word.containsMatchIn(it) }
    }

/**
 * The layout most German till receipts share: `name amount`, an optional quantity or weight row, a total at
 * `SUMME` or similar. It will not read every shop's receipt; the review screen is where mistakes get fixed.
 */
fun parseGenericReceipt(rows: List<String>): ParsedReceipt {
    val printed = rows.map(::clean).filter { it.isNotEmpty() }
    val cleaned = printed.map { it.replace(LOOSE_AMOUNT, "$1,$2").replace(LETTER_ZERO, "$10,$2") }
    val totalAt = cleaned.indexOfFirst { row -> TOTAL_ROWS.any { it.matches(row) } }
    val end = if (totalAt >= 0) totalAt else cleaned.indexOfFirst { PAYMENT.containsMatchIn(it) }
    val itemRows = if (end >= 0) cleaned.take(end) else cleaned

    val lines = mutableListOf<ReceiptLine>()
    var deposit = 0
    // A quantity row that did not fit the product above waits for the product below.
    var waiting: Pair<Int, Int>? = null

    for (row in itemRows) {
        val quantity = QUANTITY.matchEntire(row)
        val weighed = WEIGHED.find(row)
        val item = ITEM.matchEntire(row)
        val inline = INLINE.matchEntire(row)
        when {
            inline != null -> {
                val (name, printedUnit, countText, amountText) = inline.destructured
                val count = countText.toInt()
                val amount = cents(amountText)
                // The amount is what adds up to the total. A misread unit price is worked out from it.
                val unit =
                    when {
                        count > 0 && count * cents(printedUnit) == amount -> cents(printedUnit)
                        count > 0 && amount % count == 0 -> amount / count
                        else -> amount
                    }
                if (amount > 0) {
                    lines +=
                        ReceiptLine(
                            name.trim(),
                            if (unit ==
                                amount
                            ) {
                                1.0
                            } else {
                                count.toDouble()
                            },
                            PriceUnit.PIECE,
                            unit,
                            amount,
                        )
                }
            }

            quantity != null -> {
                val count = quantity.groupValues[1].toInt()
                val unit = cents(quantity.groupValues[2])
                val last = lines.lastOrNull()
                if (last != null && last.unit == PriceUnit.PIECE && count * unit == last.grossCents) {
                    lines[lines.lastIndex] = last.copy(quantity = count.toDouble(), unitCents = unit)
                } else {
                    waiting = count to unit
                }
            }

            weighed != null -> {
                lines.lastOrNull()?.let { last ->
                    lines[lines.lastIndex] =
                        last.copy(
                            quantity = kilos(weighed.groupValues[1]),
                            unit = PriceUnit.KG,
                            unitCents = cents(weighed.groupValues[2]),
                        )
                }
            }

            item != null && !NOT_A_PRODUCT.containsMatchIn(row) -> {
                val name = item.groupValues[1].trim()
                val amount = cents(item.groupValues[2])
                when {
                    isDeposit(name) || name.startsWith("leergut", ignoreCase = true) -> {
                        deposit += amount
                    }

                    amount < 0 || DISCOUNT_WORD.containsMatchIn(name) -> {
                        lines.lastOrNull()?.let { last ->
                            lines[lines.lastIndex] =
                                last.copy(discountCents = last.discountCents + kotlin.math.abs(amount))
                        }
                    }

                    amount > 0 -> {
                        val fits = waiting?.takeIf { it.first * it.second == amount }
                        lines +=
                            ReceiptLine(
                                name,
                                fits?.first?.toDouble() ?: 1.0,
                                PriceUnit.PIECE,
                                fits?.second ?: amount,
                                amount,
                            )
                        waiting = null
                    }
                }
            }
        }
    }

    val place = findPlace(cleaned)
    return ParsedReceipt(
        boughtOn = findDate(printed) ?: findPlainDate(printed),
        postalCode = place?.first,
        totalCents =
            if (totalAt >= 0) {
                TOTAL_ROWS.firstNotNullOf { it.matchEntire(cleaned[totalAt]) }.groupValues[1].let(::cents)
            } else {
                null
            },
        lines = lines,
        depositCents = deposit,
        city = place?.second,
        chain = findChain(cleaned),
    )
}

private fun findPlainDate(rows: List<String>): LocalDate? =
    rows.firstNotNullOfOrNull { row ->
        PLAIN_DATE.find(row)?.let { match ->
            val (day, month, year) = match.destructured
            val fullYear = if (year.length == 2) 2000 + year.toInt() else year.toInt()
            runCatching {
                LocalDate(
                    fullYear,
                    month.toInt(),
                    day.toInt(),
                )
            }.getOrNull()?.takeIf { fullYear in 2000..2100 }
        }
    }
