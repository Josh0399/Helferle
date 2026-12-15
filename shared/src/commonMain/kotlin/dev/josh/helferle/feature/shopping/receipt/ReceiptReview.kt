package dev.josh.helferle.feature.shopping.receipt

import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.price.PriceUnit
import kotlinx.datetime.LocalDate

/** One line on the review screen. The user can skip it ([include]), rename it or fix its price. */
data class ReviewLine(
    val name: String,
    val unit: PriceUnit,
    val unitCents: Int,
    /** What the line cost after discounts, only to compare with the total. */
    val netCents: Int,
    val include: Boolean = true,
)

/**
 * A parsed receipt as the user sees it before anything is saved. [difference] is the printed total minus
 * the lines and the deposit: 0 means everything was read correctly.
 */
data class ReceiptReview(
    val boughtOn: LocalDate,
    val dateFound: Boolean,
    val totalCents: Int,
    val totalFound: Boolean,
    val depositCents: Int,
    val shopId: String?,
    val lines: List<ReviewLine>,
    /** The branch printed on the receipt when no shop of the user has its postal code: it can be created on save. */
    val proposedShop: ShopDraft? = null,
    /** True while the proposed shop is the choice. Saving then creates the shop (or reuses one made in the meantime). */
    val createProposed: Boolean = false,
) {
    val difference: Int get() = totalCents - lines.sumOf { it.netCents } - depositCents
    val balanced: Boolean get() = totalFound && difference == 0

    /** What will be saved: included lines with a name and a price. */
    fun priceRows(): List<ReceiptPriceRow> =
        lines
            .filter { it.include && it.unitCents > 0 && it.name.isNotBlank() }
            .map { ReceiptPriceRow(it.name.trim(), "", it.unitCents, it.unit) }
}

/**
 * Turns parser output into a review. A missing date becomes [today] and a missing total the sum of the
 * lines, both flagged so the screen can say so. The shop is the one with the receipt's postal code, if exactly one.
 * If the user has none with that code, a new Lidl shop is proposed, named after the city, and chosen by default.
 */
fun buildReview(
    parsed: ParsedReceipt,
    shops: List<Shop>,
    today: LocalDate,
): ReceiptReview {
    val byPostalCode = parsed.postalCode?.let { code -> shops.filter { it.postalCode == code } }.orEmpty()
    val proposed =
        parsed.postalCode?.takeIf { byPostalCode.isEmpty() }?.let { code ->
            ShopDraft(
                name = listOfNotNull("Lidl", parsed.city).joinToString(" "),
                chain = ShopChain.LIDL,
                postalCode = code,
            )
        }
    return ReceiptReview(
        boughtOn = parsed.boughtOn ?: today,
        dateFound = parsed.boughtOn != null,
        totalCents = parsed.totalCents ?: (parsed.itemsCents + parsed.depositCents),
        totalFound = parsed.totalCents != null,
        depositCents = parsed.depositCents,
        shopId = byPostalCode.singleOrNull()?.id,
        lines = parsed.lines.map { ReviewLine(it.name, it.unit, it.unitCents, it.netCents) },
        proposedShop = proposed,
        createProposed = proposed != null,
    )
}
