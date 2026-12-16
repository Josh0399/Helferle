package dev.josh.helferle.feature.shopping.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingItemDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingList
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.price.ListTotal
import dev.josh.helferle.feature.shopping.price.PriceBook
import dev.josh.helferle.feature.shopping.price.PriceEstimate
import dev.josh.helferle.feature.shopping.price.PriceIndex
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.price.estimatePrice
import dev.josh.helferle.feature.shopping.price.listTotal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

// Keeps the database flows alive during short pauses such as screen rotation.
private const val STOP_TIMEOUT_MS = 5_000L

data class ShoppingListsUiState(
    val lists: List<ShoppingList> = emptyList(),
    val trash: List<ShoppingList> = emptyList(),
    val loading: Boolean = true,
)

/** Overview of all shopping lists. */
class ShoppingListsViewModel(
    private val shopping: ShoppingUseCases,
) : ViewModel() {
    val state: StateFlow<ShoppingListsUiState> =
        combine(shopping.observeLists(), shopping.observeDeletedLists()) { lists, trash ->
            ShoppingListsUiState(lists = lists, trash = trash, loading = false)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShoppingListsUiState())

    /** Creates a list and hands its id to [onCreated], so the UI can open it right away. */
    fun add(
        name: String,
        onCreated: (String) -> Unit,
    ) {
        if (name.isNotBlank()) perform { onCreated(shopping.addList(name)) }
    }

    fun rename(
        id: String,
        name: String,
    ) {
        if (name.isNotBlank()) perform { shopping.renameList(id, name) }
    }

    fun delete(id: String) = perform { shopping.deleteList(id) }

    fun restore(id: String) = perform { shopping.restoreList(id) }

    fun deleteForever(id: String) = perform { shopping.deleteListForever(id) }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}

data class ShoppingListUiState(
    /** Null while loading, or when the list no longer exists. */
    val list: ShoppingList? = null,
    val open: List<ShoppingItem> = emptyList(),
    val checked: List<ShoppingItem> = emptyList(),
    val trash: List<ShoppingItem> = emptyList(),
    val shops: List<Shop> = emptyList(),
    val book: PriceBook = PriceBook(),
    /** Known estimates by item id. Items without an entry have no price yet. */
    val estimates: Map<String, PriceEstimate> = emptyMap(),
    val total: ListTotal = ListTotal(cents = 0, known = 0, unknown = 0),
    val loading: Boolean = true,
)

/** One shopping list with its items. */
class ShoppingListViewModel(
    private val shopping: ShoppingUseCases,
    private val listId: String,
) : ViewModel() {
    // The price index is built once per change of the price book, not once per change of the list: tapping + or -
    // must not cut every product name into words again.
    private val indexedBook = shopping.observePriceBook().map { book -> book to PriceIndex(book) }

    val state: StateFlow<ShoppingListUiState> =
        combine(
            shopping.observeList(listId),
            shopping.observeItems(listId),
            shopping.observeTrash(listId),
            shopping.observeShops(),
            indexedBook,
        ) { list, items, trash, shops, (book, index) ->
            val (checked, open) = items.partition { it.checked }
            val shopId = list?.shop?.id
            val found = items.associate { it.id to estimatePrice(it, shopId, index) }
            ShoppingListUiState(
                list = list,
                open = open,
                checked = checked,
                trash = trash,
                shops = shops,
                book = book,
                estimates = found.mapNotNull { (id, estimate) -> estimate?.let { id to it } }.toMap(),
                total = listTotal(found.values),
                loading = false,
            )
        }.flowOn(Dispatchers.Default) // the estimates are work for a background thread, not the UI thread
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), ShoppingListUiState())

    /** Quick add from the input field: name only. Known names are reused (ADR 0018). */
    fun add(name: String) {
        if (name.isNotBlank()) perform { shopping.addItem(listId, name) }
    }

    fun update(
        id: String,
        draft: ShoppingItemDraft,
    ) = perform { shopping.updateItem(id, draft) }

    /** +1 / -1 from the row buttons. */
    fun changeQuantity(
        id: String,
        delta: Double,
    ) = perform { shopping.changeQuantity(id, delta) }

    /** Drop after dragging: [afterId] is the item now above, null at the top. */
    fun move(
        id: String,
        afterId: String?,
    ) = perform { shopping.moveItem(listId, id, afterId) }

    fun setChecked(
        id: String,
        checked: Boolean,
    ) = perform { shopping.setChecked(id, checked) }

    fun delete(id: String) = perform { shopping.deleteItem(id) }

    fun restore(ids: Collection<String>) = perform { shopping.restoreItems(listId, ids) }

    /** Moves all checked items to the trash, then hands their ids to [onDone] so the UI can offer undo. */
    fun finishShopping(onDone: (List<String>) -> Unit) = perform { onDone(shopping.finishShopping(listId)) }

    fun deleteForever(id: String) = perform { shopping.deleteItemForever(listId, id) }

    fun setShop(shopId: String?) = perform { shopping.setListShop(listId, shopId) }

    /** A shop made from this list's sheet is put on the list right away. */
    fun createShop(draft: ShopDraft) =
        perform {
            val id = shopping.addShop(draft)
            shopping.setListShop(listId, id)
        }

    fun updateShop(
        id: String,
        draft: ShopDraft,
    ) = perform { shopping.updateShop(id, draft) }

    fun deleteShop(id: String) = perform { shopping.deleteShop(id) }

    fun restoreShop(id: String) = perform { shopping.restoreShop(id) }

    /** Back to automatic: the usual product decides. */
    fun automaticPrice(itemId: String) = perform { shopping.chooseProduct(itemId, null) }

    fun chooseProduct(
        itemId: String,
        productId: String,
    ) = perform { shopping.chooseProduct(itemId, productId) }

    fun typePrice(
        itemId: String,
        cents: Int,
    ) = perform { shopping.setCustomPrice(itemId, cents) }

    /** Saves a price for a product at this list's shop, and uses that product for the item. */
    fun rememberPrice(
        itemId: String,
        productName: String,
        group: String,
        cents: Int,
        unit: PriceUnit,
    ) = perform {
        val productId =
            shopping.addPrice(
                productName,
                group,
                cents,
                state.value.list
                    ?.shop
                    ?.id,
                unit = unit,
            )
        shopping.chooseProduct(itemId, productId)
    }

    fun emptyTrash() = perform { shopping.emptyTrash(listId) }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }
}
