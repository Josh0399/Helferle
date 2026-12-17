package dev.josh.helferle.feature.shopping.domain

import kotlinx.coroutines.flow.first
import kotlin.math.roundToLong

// Putting a whole set of needs, such as the ingredients of a recipe, on a list (ADR 0033).

private const val SMALL_PER_BIG = 1000.0
private const val THOUSANDTHS = 1000.0

/** Something that is needed. [amount] and [unit] are both null when a shop could not sell the amount, like 2 EL. */
data class WantedItem(
    val name: String,
    val amount: Double? = null,
    val unit: ShoppingUnit? = null,
)

/** What adding one [WantedItem] will do to the list. */
sealed interface Addition {
    val name: String

    data class New(
        override val name: String,
        val quantity: Double,
        val unit: ShoppingUnit,
    ) : Addition

    /** The item is on the list and its amount goes up. [by] is already in the item's [unit]. */
    data class Raise(
        override val name: String,
        val from: Double,
        val by: Double,
        val unit: ShoppingUnit,
    ) : Addition

    /** The item is on the list and nothing is known that could be added to it. */
    data class AlreadyThere(
        override val name: String,
    ) : Addition

    /** The item is on the list in a unit that does not convert, such as pieces and grams. No guessing. */
    data class CheckAmount(
        override val name: String,
        val onList: Double,
        val unit: ShoppingUnit,
    ) : Addition
}

/**
 * What would happen if [wanted] was put on a list that holds [onList], one [Addition] per entry and in the same
 * order. A name that is wanted twice sees the result of its first entry.
 */
fun planAdditions(
    wanted: List<WantedItem>,
    onList: List<ShoppingItem>,
): List<Addition> {
    val state = onList.map { ShoppingItemDraft(it.name, it.quantity, it.unit) }.toMutableList()
    return wanted.map { want ->
        val name = cleanName(want.name)
        val index = state.indexOfFirst { sameName(it.name, name) }
        if (index < 0) {
            val new = Addition.New(name, want.amount ?: 1.0, want.unit ?: ShoppingUnit.PCS)
            state += ShoppingItemDraft(name, new.quantity, new.unit)
            return@map new
        }
        val item = state[index]
        if (want.amount == null || want.unit == null) return@map Addition.AlreadyThere(item.name)
        val by =
            convert(want.amount, from = want.unit, to = item.unit)
                ?: return@map Addition.CheckAmount(item.name, item.quantity, item.unit)
        state[index] = item.copy(quantity = item.quantity + by)
        Addition.Raise(item.name, from = item.quantity, by = by, unit = item.unit)
    }
}

private fun convert(
    amount: Double,
    from: ShoppingUnit,
    to: ShoppingUnit,
): Double? {
    val converted =
        when (from to to) {
            ShoppingUnit.G to ShoppingUnit.KG, ShoppingUnit.ML to ShoppingUnit.L -> amount / SMALL_PER_BIG
            ShoppingUnit.KG to ShoppingUnit.G, ShoppingUnit.L to ShoppingUnit.ML -> amount * SMALL_PER_BIG
            else -> amount.takeIf { from == to } ?: return null
        }
    return (converted * THOUSANDTHS).roundToLong() / THOUSANDTHS
}

/** Puts several needs on a list at once, through [AddShoppingItem], and takes them off again. */
class AddToShoppingList(
    private val repository: ShoppingRepository,
    private val add: AddShoppingItem,
    private val undoAdd: UndoAddShoppingItem,
) {
    /** Returns what [undo] needs. Planned again here, so the list may have changed since a preview. */
    suspend operator fun invoke(
        listId: String,
        wanted: List<WantedItem>,
    ): List<AddedItem> =
        planAdditions(wanted, repository.observeItems(listId).first()).mapNotNull { addition ->
            when (addition) {
                is Addition.New -> add(listId, addition.name, addition.quantity, addition.unit)
                is Addition.Raise -> add(listId, addition.name, addition.by, addition.unit)
                is Addition.AlreadyThere, is Addition.CheckAmount -> null
            }
        }

    suspend fun undo(
        listId: String,
        added: List<AddedItem>,
    ) = added.asReversed().forEach { undoAdd(listId, it) }
}
