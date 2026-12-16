package dev.josh.helferle.feature.shopping.domain

import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PriceBook
import dev.josh.helferle.feature.shopping.price.PriceSource
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.AliasChanges
import dev.josh.helferle.feature.shopping.receipt.ReceiptAlias
import dev.josh.helferle.feature.shopping.receipt.ReceiptPriceRow
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate

/** Storage for shopping lists and items. Only the use cases call this (ADR 0005). */
interface ShoppingRepository {
    fun observeLists(): Flow<List<ShoppingList>>

    fun observeDeletedLists(): Flow<List<ShoppingList>>

    fun observeList(id: String): Flow<ShoppingList?>

    suspend fun insertList(
        id: String,
        name: String,
        now: Long,
    )

    suspend fun renameList(
        id: String,
        name: String,
        now: Long,
    )

    suspend fun softDeleteList(
        id: String,
        now: Long,
    )

    suspend fun restoreList(
        id: String,
        now: Long,
    )

    /** Removes a trashed list and all its items. Does nothing for an active list. */
    suspend fun deleteListForever(id: String)

    fun observeShops(): Flow<List<Shop>>

    suspend fun insertShop(
        id: String,
        draft: ShopDraft,
        now: Long,
    )

    suspend fun updateShop(
        id: String,
        draft: ShopDraft,
        now: Long,
    )

    suspend fun softDeleteShop(
        id: String,
        now: Long,
    )

    suspend fun restoreShop(
        id: String,
        now: Long,
    )

    /** Puts a list in a shop, or takes it out of its shop when [shopId] is null. */
    suspend fun setListShop(
        listId: String,
        shopId: String?,
        now: Long,
    )

    fun observePriceBook(): Flow<PriceBook>

    /** Adds a price. Reuses the product with the same name and group, or creates it as [newProductId].
     * Returns the id of the product the price belongs to.
     */
    suspend fun insertPrice(
        newProductId: String,
        productName: String,
        group: String,
        priceId: String,
        shopId: String?,
        amountCents: Int,
        boughtOn: LocalDate,
        source: PriceSource,
        unit: PriceUnit,
        now: Long,
    ): String

    /** The id of the receipt with this shop, day and total, or null. Used to refuse the same receipt twice. */
    suspend fun findReceipt(
        shopId: String?,
        boughtOn: LocalDate,
        totalCents: Int,
    ): String?

    /** The remembered decisions for printed receipt names. */
    suspend fun loadReceiptAliases(): List<ReceiptAlias>

    /** Stores a receipt, all its prices and what it teaches in one transaction. Products are reused by name. */
    suspend fun insertReceipt(
        receiptId: String,
        shopId: String?,
        boughtOn: LocalDate,
        totalCents: Int,
        rows: List<ReceiptPriceRow>,
        newId: () -> String,
        now: Long,
        aliases: AliasChanges = AliasChanges(),
    )

    suspend fun softDeleteProduct(
        id: String,
        now: Long,
    )

    suspend fun restoreProduct(
        id: String,
        now: Long,
    )

    /** Changes a product. Throws [IllegalArgumentException] if another active product has this name. */
    suspend fun updateProduct(
        id: String,
        name: String,
        group: String,
        packSize: PackSize?,
        now: Long,
    )

    suspend fun softDeletePrice(
        id: String,
        now: Long,
    )

    /** Sets a chosen product or a typed price on an item. Both null means automatic. */
    suspend fun setItemPricing(
        itemId: String,
        productId: String?,
        customPriceCents: Int?,
        now: Long,
    )

    fun observeItems(listId: String): Flow<List<ShoppingItem>>

    fun observeDeletedItems(listId: String): Flow<List<ShoppingItem>>

    /** Every item of a list, trashed ones too, in manual order. */
    suspend fun loadAllItems(listId: String): List<ShoppingItem>

    /** Writes new positions (item id to sort key) in one go. */
    suspend fun setSortKeys(
        keys: Map<String, Double>,
        now: Long,
    )

    suspend fun insertItem(
        id: String,
        listId: String,
        draft: ShoppingItemDraft,
        now: Long,
    )

    suspend fun updateItem(
        id: String,
        draft: ShoppingItemDraft,
        now: Long,
    )

    /** Adds [delta] to the quantity. Does nothing if the result would be 0 or less. */
    suspend fun changeQuantity(
        id: String,
        delta: Double,
        now: Long,
    )

    suspend fun setChecked(
        id: String,
        checkedAt: Long?,
        now: Long,
    )

    suspend fun softDeleteItem(
        id: String,
        now: Long,
    )

    suspend fun restoreItems(
        ids: Collection<String>,
        now: Long,
    )

    /** Moves every active item of a list (checked or not) to the trash and returns their ids. */
    suspend fun softDeleteAllItems(
        listId: String,
        now: Long,
    ): List<String>

    suspend fun deleteItemForever(id: String)

    suspend fun emptyTrash(listId: String)
}
