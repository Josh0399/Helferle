package dev.josh.helferle.feature.shopping.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.Ordered
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.core.model.keysAfterMove
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PriceBook
import dev.josh.helferle.feature.shopping.price.PriceSource
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AliasChanges
import dev.josh.helferle.feature.shopping.receipt.ReceiptAlias
import dev.josh.helferle.feature.shopping.receipt.ReceiptImportResult
import dev.josh.helferle.feature.shopping.receipt.ReceiptPriceRow
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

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

    // Shops
    val observeShops = ObserveShops(repository)
    val addShop = AddShop(repository, ids, time)
    val updateShop = UpdateShop(repository, time)
    val deleteShop = DeleteShop(repository, time)
    val restoreShop = RestoreShop(repository, time)
    val setListShop = SetListShop(repository, time)

    // Prices (ADR 0024)
    val observePriceBook = ObservePriceBook(repository)
    val addPrice = AddPrice(repository, ids, time)
    val importReceipt = ImportReceipt(repository, ids, time)
    val loadReceiptAliases = LoadReceiptAliases(repository)
    val deleteProduct = DeleteProduct(repository, time)
    val restoreProduct = RestoreProduct(repository, time)
    val updateProduct = UpdateProduct(repository, time)
    val deletePrice = DeletePrice(repository, time)
    val chooseProduct = ChooseProduct(repository, time)
    val setCustomPrice = SetCustomPrice(repository, time)

    // Items
    val observeItems = ObserveShoppingItems(repository)
    val observeTrash = ObserveShoppingTrash(repository)
    val addItem = AddShoppingItem(repository, ids, time)
    val undoAddItem = UndoAddShoppingItem(repository, time)
    val addToList = AddToShoppingList(repository, addItem, undoAddItem)
    val updateItem = UpdateShoppingItem(repository, time)
    val changeQuantity = ChangeShoppingItemQuantity(repository, time)
    val moveItem = MoveShoppingItem(repository, time)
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

// Shops ----------------------------------------------------------------------

class ObserveShops(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(): Flow<List<Shop>> = repository.observeShops()
}

class AddShop(
    private val repository: ShoppingRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    /** Returns the id of the new shop. */
    suspend operator fun invoke(draft: ShopDraft): String {
        val id = ids.newId()
        repository.insertShop(id, draft.validated(), time.nowMillis())
        return id
    }
}

class UpdateShop(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        draft: ShopDraft,
    ) = repository.updateShop(id, draft.validated(), time.nowMillis())
}

/** Soft delete. Lists keep their link, so a restored shop is back on its lists. */
class DeleteShop(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.softDeleteShop(id, time.nowMillis())
}

class RestoreShop(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.restoreShop(id, time.nowMillis())
}

class SetListShop(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        listId: String,
        shopId: String?,
    ) = repository.setListShop(listId, shopId, time.nowMillis())
}

// Prices ---------------------------------------------------------------------

class ObservePriceBook(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(): Flow<PriceBook> = repository.observePriceBook()
}

/**
 * Remembers what a product cost: [amountCents] for one piece or pack, at [shopId] (optional), on [boughtOn]
 * (default: today). Creates the product when there is none with this name and group. A blank [group] means
 * the product is its own group. Returns the product id.
 */
class AddPrice(
    private val repository: ShoppingRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        productName: String,
        group: String,
        amountCents: Int,
        shopId: String? = null,
        boughtOn: LocalDate? = null,
        source: PriceSource = PriceSource.MANUAL,
        unit: PriceUnit = PriceUnit.PIECE,
    ): String {
        require(amountCents > 0) { "Price must be greater than 0" }
        val name = validName(productName)
        val now = time.nowMillis()
        val day = boughtOn ?: Instant.fromEpochMilliseconds(now).toLocalDateTime(TimeZone.currentSystemDefault()).date
        return repository.insertPrice(
            newProductId = ids.newId(),
            productName = name,
            group = group.trim().ifEmpty { name },
            priceId = ids.newId(),
            shopId = shopId,
            amountCents = amountCents,
            boughtOn = day,
            source = source,
            unit = unit,
            now = now,
        )
    }
}

/** How the user filed printed receipt names before, by [ReceiptAlias.printedName]. */
class LoadReceiptAliases(
    private val repository: ShoppingRepository,
) {
    suspend operator fun invoke(): Map<String, ReceiptAlias> =
        repository.loadReceiptAliases().associateBy {
            it.printedName
        }
}

/**
 * Stores the prices of a reviewed receipt: one price per row, at [shopId], on [boughtOn]. A receipt with the
 * same shop, day and total is refused as a duplicate, so importing a screenshot twice changes nothing.
 * The rows are what the user confirmed on the review screen, never raw OCR output.
 */
class ImportReceipt(
    private val repository: ShoppingRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        shopId: String?,
        boughtOn: LocalDate,
        totalCents: Int,
        rows: List<ReceiptPriceRow>,
        aliases: AliasChanges = AliasChanges(),
    ): ReceiptImportResult {
        require(totalCents > 0) { "Total must be greater than 0" }
        require(rows.isNotEmpty()) { "A receipt needs at least one price" }
        val cleaned =
            rows.map {
                require(it.amountCents > 0) { "Price must be greater than 0" }
                val name = validName(it.productName)
                it.copy(productName = name, group = it.group.trim().ifEmpty { name })
            }
        if (repository.findReceipt(shopId, boughtOn, totalCents) != null) return ReceiptImportResult.Duplicate
        repository.insertReceipt(
            ids.newId(),
            shopId,
            boughtOn,
            totalCents,
            cleaned,
            ids::newId,
            time.nowMillis(),
            aliases,
        )
        return ReceiptImportResult.Imported(cleaned.size)
    }
}

/** Soft delete. Its prices stay stored but are ignored while the product is in the trash. */
class DeleteProduct(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.softDeleteProduct(id, time.nowMillis())
}

class RestoreProduct(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.restoreProduct(id, time.nowMillis())
}

/** Renames a product, files it in a group (blank: its own group) and sets or clears its pack size. */
class UpdateProduct(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        name: String,
        group: String,
        packSize: PackSize?,
    ) {
        val clean = validName(name)
        repository.updateProduct(id, clean, group.trim().ifEmpty { clean }, packSize, time.nowMillis())
    }
}

class DeletePrice(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.softDeletePrice(id, time.nowMillis())
}

/** Pins an item to a product from the history. A null [productId] goes back to automatic. */
class ChooseProduct(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        itemId: String,
        productId: String?,
    ) = repository.setItemPricing(itemId, productId, null, time.nowMillis())
}

/** A price typed by the user for one piece or pack. A null [cents] goes back to automatic. */
class SetCustomPrice(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        itemId: String,
        cents: Int?,
    ) {
        require(cents == null || cents > 0) { "Price must be greater than 0" }
        repository.setItemPricing(itemId, null, cents, time.nowMillis())
    }
}

// Items ----------------------------------------------------------------------

class ObserveShoppingItems(
    private val repository: ShoppingRepository,
) {
    operator fun invoke(listId: String): Flow<List<ShoppingItem>> = repository.observeItems(listId)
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

/** Drag and drop: puts an open item right after [afterId], or at the top when that is null. */
class MoveShoppingItem(
    private val repository: ShoppingRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        listId: String,
        id: String,
        afterId: String?,
    ) {
        val rows =
            repository.loadAllItems(listId).map {
                Ordered(it.id, it.sortKey, movable = !it.checked && it.deletedAt == null)
            }
        val keys = keysAfterMove(rows, id, afterId)
        if (keys.isNotEmpty()) repository.setSortKeys(keys, time.nowMillis())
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
 * Deletes everything in one list's trash, for good. A bulk action: user-triggered from the UI with
 * confirmation only, never exposed to the AI (ADR 0006).
 */
class EmptyShoppingTrash(
    private val repository: ShoppingRepository,
) {
    suspend operator fun invoke(listId: String) = repository.emptyTrash(listId)
}

// Validation -----------------------------------------------------------------

// Single spaces, so "Frische  Milch" and "Frische Milch" are the same name (products are found by name).
private fun validName(name: String): String =
    cleanName(name).also { require(it.isNotEmpty()) { "Name must not be blank" } }

private val POSTAL_CODE = Regex("\\d{5}")

/** Trims the name and the postal code. The postal code is optional, but if given it has 5 digits. */
internal fun ShopDraft.validated(): ShopDraft {
    val code = postalCode.trim()
    require(code.isEmpty() || POSTAL_CODE.matches(code)) { "Postal code must be 5 digits" }
    return copy(name = validName(name), postalCode = code)
}

/** Trims the name and checks the rules every write must follow. */
internal fun ShoppingItemDraft.validated(): ShoppingItemDraft {
    require(quantity > 0 && quantity.isFinite()) { "Quantity must be greater than 0" }
    return copy(name = validName(name))
}
