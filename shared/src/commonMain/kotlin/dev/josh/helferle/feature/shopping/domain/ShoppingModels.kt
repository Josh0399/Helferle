package dev.josh.helferle.feature.shopping.domain

import kotlin.math.roundToLong

/** A shopping list with live item counts (trashed items are not counted). */
data class ShoppingList(
    val id: String,
    val name: String,
    val openCount: Int,
    val checkedCount: Int,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
)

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

/** Units are stored by [code], so renaming an enum entry never breaks old rows. */
enum class ShoppingUnit(
    val code: String,
) {
    PCS("pcs"),
    G("g"),
    KG("kg"),
    ML("ml"),
    L("l"),
    PACK("pack"),
    ;

    companion object {
        /** Unknown codes (for example from a newer app version) fall back to pieces. */
        fun fromCode(code: String): ShoppingUnit = entries.firstOrNull { it.code == code } ?: PCS
    }
}

/** "1 pcs", "0.5 kg", "2.25 l". */
fun formatQuantity(
    quantity: Double,
    unit: ShoppingUnit,
): String = "${formatAmount(quantity)} ${unit.code}"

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
