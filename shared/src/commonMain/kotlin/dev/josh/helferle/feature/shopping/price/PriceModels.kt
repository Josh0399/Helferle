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
    /** How much one piece or pack holds, if known. It lets a piece price and a kg or L price convert. */
    val packSize: PackSize? = null,
)

/** What a piece or pack of a product holds: 450 g, 330 ml. */
data class PackSize(
    val amount: Double,
    val unit: PackUnit,
) {
    /** The amount in kg or litres. */
    val inBasisUnits: Double get() = amount / GRAMS_PER_KG

    companion object {
        /** A pack size from user input or the AI. Null unless the amount is a sensible positive number. */
        fun of(
            amount: Double?,
            unit: PackUnit?,
        ): PackSize? =
            if (amount != null && unit != null && amount.isFinite() && amount > 0 && amount <= MAX_PACK) {
                PackSize(amount, unit)
            } else {
                null
            }
    }
}

/** The small unit a pack size is given in. [basis] is the price unit it converts to. */
enum class PackUnit(
    val code: String,
    val basis: PriceUnit,
) {
    G("g", PriceUnit.KG),
    ML("ml", PriceUnit.L),
    ;

    companion object {
        fun fromCode(code: String?): PackUnit? = entries.firstOrNull { it.code == code }
    }
}

private const val GRAMS_PER_KG = 1000.0
private const val MAX_PACK = 100_000.0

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
