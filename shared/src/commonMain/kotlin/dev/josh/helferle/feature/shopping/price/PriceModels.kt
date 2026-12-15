package dev.josh.helferle.feature.shopping.price

import kotlinx.datetime.LocalDate

/**
 * Something you can buy, as printed or typed ("Biol. Fri.Milch 3,8%"). [group] is plain text ("Milch"):
 * all products of one group are alternatives for the same shopping item (ADR 0024).
 */
data class Product(
    val id: String,
    val name: String,
    val group: String,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

/** What was paid once: [amountCents] for one piece or pack of a product, at a shop (if known), on a day. */
data class Price(
    val id: String,
    val productId: String,
    val shopId: String?,
    val amountCents: Int,
    val boughtOn: LocalDate,
    val source: PriceSource,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    /** What [amountCents] is for: one piece or pack, one kg or one litre. */
    val unit: PriceUnit = PriceUnit.PIECE,
    /** The imported receipt this price came from, if any. */
    val receiptId: String? = null,
)

/** The unit a price is for. Items in g or ml are converted to kg or L in the background. */
enum class PriceUnit(
    val code: String,
    val label: String,
) {
    PIECE("pcs", "piece"),
    KG("kg", "kg"),
    L("l", "L"),
    ;

    companion object {
        fun fromCode(code: String): PriceUnit = entries.firstOrNull { it.code == code } ?: PIECE
    }
}

/** Where a price came from. Stored by [code], like the other enums. */
enum class PriceSource(
    val code: String,
) {
    MANUAL("manual"),
    RECEIPT("receipt"),
    ;

    companion object {
        fun fromCode(code: String): PriceSource = entries.firstOrNull { it.code == code } ?: MANUAL
    }
}

/** All active products and prices. Small enough to hold in memory and filter in plain Kotlin. */
data class PriceBook(
    val products: List<Product> = emptyList(),
    val prices: List<Price> = emptyList(),
)

/** "1,15 €" from cents. */
fun formatCents(cents: Int): String {
    val sign = if (cents < 0) "-" else ""
    val abs = kotlin.math.abs(cents)
    return "$sign${abs / 100},${(abs % 100).toString().padStart(2, '0')} €"
}

/** Reads "1,15", "1.15" or "2" as cents. Returns null for anything that is not a positive amount. */
fun parseCents(text: String): Int? {
    val number = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    if (!number.isFinite() || number <= 0 || number > MAX_EURO) return null
    return kotlin.math.round(number * 100).toInt()
}

private const val MAX_EURO = 100_000.0
