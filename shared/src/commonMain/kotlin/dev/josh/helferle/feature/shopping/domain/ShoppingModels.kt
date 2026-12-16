package dev.josh.helferle.feature.shopping.domain

import kotlin.math.roundToLong

/** A shopping list with live item counts (trashed items are not counted) and its shop, if it has one. */
data class ShoppingList(
    val id: String,
    val name: String,
    val openCount: Int,
    val checkedCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    val shop: Shop? = null,
)

/** A shop. Only a postal code, never an address (ADR 0023). */
data class Shop(
    val id: String,
    val name: String,
    val chain: ShopChain,
    val postalCode: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
) {
    fun toDraft() = ShopDraft(name = name, chain = chain, postalCode = postalCode.orEmpty())

    /** "REWE · 68199", or just the name when there is no postal code. */
    val label: String get() = if (postalCode.isNullOrEmpty()) name else "$name · $postalCode"
}

/** What the user can edit on a shop. An empty [postalCode] means none. */
data class ShopDraft(
    val name: String,
    val chain: ShopChain = ShopChain.OTHER,
    val postalCode: String = "",
)

/** Chains are stored by [code], like [ShoppingUnit]. The user sees [label]. */
enum class ShopChain(
    val code: String,
    val label: String,
) {
    REWE("rewe", "REWE"),
    LIDL("lidl", "Lidl"),
    OTHER("other", "Other"),
    ;

    companion object {
        /** Unknown codes (for example from a newer app version) fall back to [OTHER]. */
        fun fromCode(code: String): ShopChain = entries.firstOrNull { it.code == code } ?: OTHER
    }
}

data class ShoppingItem(
    val id: String,
    val listId: String,
    val name: String,
    val quantity: Double,
    val unit: ShoppingUnit,
    val checkedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    /** Position in the manual order; smaller is further up. */
    val sortKey: Double = 0.0,
    /** A product chosen from the price history, or null for automatic (ADR 0024). */
    val productId: String? = null,
    /** A price typed by the user, in cents per piece or pack. Wins over [productId]. */
    val customPriceCents: Int? = null,
) {
    val checked: Boolean get() = checkedAt != null

    fun toDraft() = ShoppingItemDraft(name = name, quantity = quantity, unit = unit)
}

/** What the user can edit on an item. Quick add only sets the name. */
data class ShoppingItemDraft(
    val name: String,
    val quantity: Double = 1.0,
    val unit: ShoppingUnit = ShoppingUnit.PCS,
)

/**
 * Units are stored by [code], so renaming an enum entry never breaks old rows. The user sees [label].
 * [step] is what one tap on plus or minus changes.
 */
enum class ShoppingUnit(
    val code: String,
    val label: String = code,
    val step: Double = 1.0,
) {
    PCS("pcs"),
    G("g", step = 100.0),
    KG("kg"),
    ML("ml", step = 100.0),
    L("l", label = "L"),
    PACK("pack"),
    ;

    companion object {
        /** Unknown codes (for example from a newer app version) fall back to pieces. */
        fun fromCode(code: String): ShoppingUnit = entries.firstOrNull { it.code == code } ?: PCS
    }
}

/** "1 pcs", "0.5 kg", "2.25 L". Large g and ml amounts are shown in kg and L. */
fun formatQuantity(
    quantity: Double,
    unit: ShoppingUnit,
): String {
    val (amount, shownUnit) = toDisplayAmount(quantity, unit)
    return "${formatAmount(amount)} ${shownUnit.label}"
}

/** The amount and unit to show. For display only: the stored value is never changed. */
private fun toDisplayAmount(
    quantity: Double,
    unit: ShoppingUnit,
): Pair<Double, ShoppingUnit> {
    var roundedQuantity = quantity
    var cleanedUnit = unit
    if (quantity > 1000 && (unit == ShoppingUnit.G || unit == ShoppingUnit.ML)) {
        roundedQuantity = (roundedQuantity / 100).roundToLong() * 100 / 1000.0
        cleanedUnit =
            when (unit) {
                ShoppingUnit.G -> ShoppingUnit.KG
                ShoppingUnit.ML -> ShoppingUnit.L
            }
    }
    return roundedQuantity to cleanedUnit
}

/** "1", "0.5", "2.25": up to three decimals, trailing zeros dropped. */
fun formatAmount(quantity: Double): String {
    val thousandths = (quantity * 1000).roundToLong()
    val whole = thousandths / 1000
    val fraction = thousandths % 1000
    return if (fraction == 0L) "$whole" else "$whole." + fraction.toString().padStart(3, '0').trimEnd('0')
}

/** Reads user input such as "2", "0.5" or "0,5". Returns null for anything that is not a positive number. */
fun parseQuantity(text: String): Double? {
    val number = text.trim().replace(',', '.').toDoubleOrNull() ?: return null
    return number.takeIf { it > 0 && it.isFinite() }
}
