package dev.josh.helferle.feature.shopping.receipt

import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PriceUnit
import kotlinx.datetime.LocalDate

/**
 * One product line of a receipt. [unitCents] is the regular price for one [unit] (a piece, or a kg for
 * weighed goods), before discounts, so offers do not distort the price history. [grossCents] is what the
 * line cost before [discountCents], [quantity] how many pieces or kg were bought.
 */
data class ReceiptLine(
    val name: String,
    val quantity: Double,
    val unit: PriceUnit,
    val unitCents: Int,
    val grossCents: Int,
    val discountCents: Int = 0,
    /** How to file the line, if whoever read the receipt already said so (the AI does). */
    val suggested: TidyProposal? = null,
) {
    val netCents: Int get() = grossCents - discountCents
}

/**
 * What the parser found. [depositCents] is the sum of deposit lines (Pfand), negative for returned bottles.
 * Anything the parser could not read is simply missing, so [balanced] is the check: all lines plus the
 * deposit must add up to the printed total.
 */
data class ParsedReceipt(
    val boughtOn: LocalDate?,
    val postalCode: String?,
    val totalCents: Int?,
    val lines: List<ReceiptLine>,
    val depositCents: Int = 0,
    /** The city printed next to the postal code, for naming a new shop. */
    val city: String? = null,
    /** The chain the receipt is from, null if it is not one the app knows. */
    val chain: ShopChain? = ShopChain.LIDL,
) {
    val itemsCents: Int get() = lines.sumOf { it.netCents }
    val balanced: Boolean get() = totalCents != null && itemsCents + depositCents == totalCents
}

/** One price to store from a receipt. A blank [group] means the product is its own group. */
data class ReceiptPriceRow(
    val productName: String,
    val group: String,
    val amountCents: Int,
    val unit: PriceUnit,
    /** What one piece holds, if known. Stored on the product when it has no pack size yet. */
    val packSize: PackSize? = null,
)

/** What an import did. A receipt with the same shop, day and total is never stored twice. */
sealed interface ReceiptImportResult {
    data class Imported(
        val prices: Int,
    ) : ReceiptImportResult

    data object Duplicate : ReceiptImportResult
}

fun ReceiptLine.toPriceRow(group: String = ""): ReceiptPriceRow = ReceiptPriceRow(name, group, unitCents, unit)
