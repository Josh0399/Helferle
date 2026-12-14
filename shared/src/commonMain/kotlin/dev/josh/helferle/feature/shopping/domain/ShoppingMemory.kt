package dev.josh.helferle.feature.shopping.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// The shopping memory (ADR 0018): the trash of a list remembers what was bought, and a name is never
// on a list twice.

private const val MAX_SUGGESTIONS = 5
private val SPACES = Regex("\\s+")

/** Trimmed, with single spaces. */
fun cleanName(name: String): String = name.trim().replace(SPACES, " ")

/**
 * Two items are the same if their names only differ in case or spacing. Typos are different items.
 * Compared here and not in SQL, because SQLite only lowercases ASCII ("Öl" would not match "öl").
 */
fun sameName(
    first: String,
    second: String,
): Boolean = itemKey(first) == itemKey(second)

private fun itemKey(name: String): String = cleanName(name).lowercase()

/** Remembered names where the name, or one of its words, starts with [typed]. Newest first. */
fun suggestNames(
    memory: List<ShoppingItem>,
    typed: String,
): List<String> {
    val start = itemKey(typed)
    if (start.isEmpty()) return emptyList()
    return memory
        .filter { item ->
            val key = itemKey(item.name)
            key.startsWith(start) || key.split(' ').any { it.startsWith(start) }
        }.take(MAX_SUGGESTIONS)
        .map { it.name }
}

/** How an item was before something was added to it. */
data class ItemState(
    val quantity: Double,
    val unit: ShoppingUnit,
    val checkedAt: Long?,
    val trashed: Boolean,
)

/** What adding did. [before] is null for a brand new item. Needed to undo it. */
data class AddedItem(
    val id: String,
    val before: ItemState?,
)

/**
 * The one way to put something on a list:
 * 1. The name is already there: its amount goes up (by 1 if none is given) and it is open again.
 * 2. The name is remembered: that item comes back, with its spelling and unit.
 * 3. Otherwise it is new.
 */
class AddShoppingItem(
    private val repository: ShoppingRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    // Two quick taps must not both find "not there yet".
    private val mutex = Mutex()

    suspend operator fun invoke(
        listId: String,
        name: String,
        quantity: Double? = null,
        unit: ShoppingUnit? = null,
    ): AddedItem =
        mutex.withLock {
            val draft =
                ShoppingItemDraft(cleanName(name), quantity ?: 1.0, unit ?: ShoppingUnit.PCS).validated()
            val active = repository.observeItems(listId).first().firstOrNull { sameName(it.name, draft.name) }
            val known =
                active
                    ?: repository.observeDeletedItems(listId).first().firstOrNull { sameName(it.name, draft.name) }
            val now = time.nowMillis()

            if (known == null) {
                val id = ids.newId()
                repository.insertItem(id, listId, draft, now)
                return@withLock AddedItem(id, before = null)
            }
            require(active == null || unit == null || unit == active.unit) {
                "${known.name} is already on the list in ${known.unit.code}"
            }
            val amount = if (active != null) active.quantity + draft.quantity else draft.quantity
            if (active == null) repository.restoreItems(listOf(known.id), now)
            // Back on the list counts as new, so it goes to the end. An open item keeps its place.
            if (active == null || active.checked) {
                val last = repository.loadAllItems(listId).maxOf { it.sortKey }
                repository.setSortKeys(mapOf(known.id to last + 1), now)
            }
            repository.updateItem(known.id, ShoppingItemDraft(known.name, amount, unit ?: known.unit), now)
            repository.setChecked(known.id, null, now)
            val before = ItemState(known.quantity, known.unit, known.checkedAt, trashed = active == null)
            AddedItem(known.id, before)
        }
}

/** Takes one [AddShoppingItem] back. */
class UndoAddShoppingItem(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        listId: String,
        added: AddedItem,
    ) {
        val now = time.nowMillis()
        val before = added.before
        if (before == null) {
            repository.softDeleteItem(added.id, now)
            return
        }
        // Deleted in the meantime: nothing left to take back.
        val item = repository.observeItems(listId).first().firstOrNull { it.id == added.id } ?: return
        repository.updateItem(added.id, ShoppingItemDraft(item.name, before.quantity, before.unit), now)
        repository.setChecked(added.id, before.checkedAt, now)
        if (before.trashed) repository.softDeleteItem(added.id, now)
    }
}

/** The trash as a memory: each name once (the newest), and none that is on the list right now. */
class ObserveShoppingTrash(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(listId: String): Flow<List<ShoppingItem>> =
        combine(repository.observeItems(listId), repository.observeDeletedItems(listId)) { active, deleted ->
            val onList = active.mapTo(mutableSetOf()) { itemKey(it.name) }
            deleted.filterNot { itemKey(it.name) in onList }.distinctBy { itemKey(it.name) }
        }
}

/**
 * Brings items back from the trash. Takes several ids so "Shopping done" can be undone in one step.
 * An item whose name is on the list again stays in the trash.
 */
class RestoreShoppingItems(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        listId: String,
        ids: Collection<String>,
    ) {
        if (ids.isEmpty()) return
        val onList = repository.observeItems(listId).first().mapTo(mutableSetOf()) { itemKey(it.name) }
        val restore =
            repository
                .observeDeletedItems(listId)
                .first()
                .filter { it.id in ids && itemKey(it.name) !in onList }
                .map { it.id }
        if (restore.isNotEmpty()) repository.restoreItems(restore, time.nowMillis())
    }
}

/**
 * Forgets a trashed item for good, with every other trashed row of the same name. Does nothing for an
 * active item. The UI must ask for confirmation first (ADR 0006).
 */
class DeleteShoppingItemForever(
    private val repository: ShoppingRepository,
) {
    suspend operator fun invoke(
        listId: String,
        id: String,
    ) {
        val deleted = repository.observeDeletedItems(listId).first()
        val name = deleted.firstOrNull { it.id == id }?.name ?: return
        deleted.filter { sameName(it.name, name) }.forEach { repository.deleteItemForever(it.id) }
    }
}
