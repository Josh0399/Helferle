package dev.josh.helferle.feature.shopping.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import kotlinx.coroutines.flow.Flow

/**
 * All shopping use cases in one place, wired from one repository (same pattern as TodoUseCases).
 * The UI and (later) the AI both go through this class, never the repository.
 */
class ShoppingUseCases(
    repository: ShoppingRepository,
    ids: IdGenerator,
    time: TimeProvider,
) {
    // Lists
    val observeLists = ObserveShoppingLists(repository)
    val observeDeletedLists = ObserveDeletedShoppingLists(repository)
    val observeList = ObserveShoppingList(repository)
    val addList = AddShoppingList(repository, ids, time)
    val renameList = RenameShoppingList(repository, time)
    val deleteList = DeleteShoppingList(repository, time)
    val restoreList = RestoreShoppingList(repository, time)
    val deleteListForever = DeleteShoppingListForever(repository)

    // Items
    val observeItems = ObserveShoppingItems(repository)
    val observeTrash = ObserveShoppingTrash(repository)
    val addItem = AddShoppingItem(repository, ids, time)
    val updateItem = UpdateShoppingItem(repository, time)
    val changeQuantity = ChangeShoppingItemQuantity(repository, time)
    val setChecked = SetShoppingItemChecked(repository, time)
    val deleteItem = DeleteShoppingItem(repository, time)
    val restoreItems = RestoreShoppingItems(repository, time)
    val finishShopping = FinishShopping(repository, time)
    val deleteItemForever = DeleteShoppingItemForever(repository)
    val emptyTrash = EmptyShoppingTrash(repository)
}

// Lists ----------------------------------------------------------------------

class ObserveShoppingLists(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(): Flow<List<ShoppingList>> = repository.observeLists()
}

class ObserveDeletedShoppingLists(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(): Flow<List<ShoppingList>> = repository.observeDeletedLists()
}

class ObserveShoppingList(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(id: String): Flow<ShoppingList?> = repository.observeList(id)
}

class AddShoppingList(
    private val repository: ShoppingRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    /** Returns the id of the new list. */
    suspend operator fun invoke(name: String): String {
        val id = ids.newId()
        repository.insertList(id, validName(name), time.nowMillis())
        return id
    }
}

class RenameShoppingList(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        name: String,
    ) = repository.renameList(id, validName(name), time.nowMillis())
}

/** Moves a list to the trash. Its items stay attached and come back with [RestoreShoppingList]. */
class DeleteShoppingList(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.softDeleteList(id, time.nowMillis())
}

class RestoreShoppingList(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.restoreList(id, time.nowMillis())
}

/**
 * Deletes a trashed list and all its items, for good. Does nothing for an active list.
 * The UI must ask for confirmation first (ADR 0006).
 */
class DeleteShoppingListForever(
    private val repository: ShoppingRepository,
) {
    suspend operator fun invoke(id: String) = repository.deleteListForever(id)
}

// Items ----------------------------------------------------------------------

class ObserveShoppingItems(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(listId: String): Flow<List<ShoppingItem>> = repository.observeItems(listId)
}

class ObserveShoppingTrash(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(listId: String): Flow<List<ShoppingItem>> = repository.observeDeletedItems(listId)
}

class AddShoppingItem(
    private val repository: ShoppingRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    /** Returns the id of the new item. */
    suspend operator fun invoke(
        listId: String,
        draft: ShoppingItemDraft,
    ): String {
        val id = ids.newId()
        repository.insertItem(id, listId, draft.validated(), time.nowMillis())
        return id
    }
}

class UpdateShoppingItem(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        draft: ShoppingItemDraft,
    ) = repository.updateItem(id, draft.validated(), time.nowMillis())
}

/** The +/- buttons: changes the amount by [delta]. The amount never drops to 0 or below. */
class ChangeShoppingItemQuantity(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        delta: Double,
    ) {
        require(delta.isFinite()) { "Delta must be a number" }
        repository.changeQuantity(id, delta, time.nowMillis())
    }
}

class SetShoppingItemChecked(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        checked: Boolean,
    ) {
        val now = time.nowMillis()
        repository.setChecked(id, if (checked) now else null, now)
    }
}

class DeleteShoppingItem(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.softDeleteItem(id, time.nowMillis())
}

/** Brings items back from the trash. Takes several ids so "Shopping done" can be undone in one step. */
class RestoreShoppingItems(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(ids: Collection<String>) {
        if (ids.isNotEmpty()) repository.restoreItems(ids, time.nowMillis())
    }
}

/**
 * "Shopping done": clears one list by moving all its items, checked or not, to the trash (soft delete),
 * and returns their ids for undo. The UI asks first when unchecked items would go too.
 * A bulk action: user-triggered from the UI only, never exposed to the AI (ADR 0006).
 */
class FinishShopping(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(listId: String): List<String> = repository.softDeleteAllItems(listId, time.nowMillis())
}

/**
 * Deletes an item that is already in the trash, for good. Does nothing for an active item.
 * The UI must ask for confirmation first (ADR 0006).
 */
class DeleteShoppingItemForever(
    private val repository: ShoppingRepository,
) {
    suspend operator fun invoke(id: String) = repository.deleteItemForever(id)
}

/**
 * Deletes everything in one list's trash, for good. A bulk action: user-triggered from the UI with
 * confirmation only, never exposed to the AI (ADR 0006).
 */
class EmptyShoppingTrash(
    private val repository: ShoppingRepository,
) {
    suspend operator fun invoke(listId: String) = repository.emptyTrash(listId)
}

// Validation -----------------------------------------------------------------

private fun validName(name: String): String = name.trim().also { require(it.isNotEmpty()) { "Name must not be blank" } }

/** Trims the name and checks the rules every write must follow. */
internal fun ShoppingItemDraft.validated(): ShoppingItemDraft {
    require(quantity > 0 && quantity.isFinite()) { "Quantity must be greater than 0" }
    return copy(name = validName(name))
}
