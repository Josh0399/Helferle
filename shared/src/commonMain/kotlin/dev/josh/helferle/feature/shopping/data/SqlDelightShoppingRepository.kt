package dev.josh.helferle.feature.shopping.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingItemDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingList
import dev.josh.helferle.feature.shopping.domain.ShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.Price
import dev.josh.helferle.feature.shopping.price.PriceBook
import dev.josh.helferle.feature.shopping.price.PriceSource
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.price.Product
import dev.josh.helferle.feature.shopping.receipt.AliasChanges
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.ReceiptAlias
import dev.josh.helferle.feature.shopping.receipt.ReceiptPriceRow
import dev.josh.helferle.feature.shopping.receipt.Tidy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

class SqlDelightShoppingRepository(
    database: HelferleDatabase,
    // IO, not Default: SQLite calls block their thread, and Default is sized for CPU work only.
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ShoppingRepository {
    private val queries = database.shoppingQueries

    override fun observeLists(): Flow<List<ShoppingList>> =
        queries.selectActiveLists(::mapList).asFlow().mapToList(dispatcher)

    override fun observeDeletedLists(): Flow<List<ShoppingList>> =
        queries.selectDeletedLists(::mapList).asFlow().mapToList(dispatcher)

    override fun observeList(id: String): Flow<ShoppingList?> =
        queries.selectListById(id, ::mapList).asFlow().mapToOneOrNull(dispatcher)

    override suspend fun insertList(
        id: String,
        name: String,
        now: Long,
    ) = write {
        queries.insertList(id = id, name = name, created_at = now, updated_at = now)
    }

    override suspend fun renameList(
        id: String,
        name: String,
        now: Long,
    ) = write {
        queries.renameList(name = name, updated_at = now, id = id)
    }

    override suspend fun softDeleteList(
        id: String,
        now: Long,
    ) = write {
        queries.softDeleteList(deleted_at = now, updated_at = now, id = id)
    }

    override suspend fun restoreList(
        id: String,
        now: Long,
    ) = write {
        queries.restoreList(updated_at = now, id = id)
    }

    override suspend fun deleteListForever(id: String) =
        write {
            // One transaction: items and list go together, or neither does.
            queries.transaction {
                queries.deleteItemsOfTrashedList(id)
                queries.deleteTrashedList(id)
            }
        }

    override fun observeShops(): Flow<List<Shop>> = queries.selectActiveShops(::mapShop).asFlow().mapToList(dispatcher)

    override suspend fun insertShop(
        id: String,
        draft: ShopDraft,
        now: Long,
    ) = write {
        queries.insertShop(id, draft.name, draft.chain.code, draft.postalCode.ifEmpty { null }, now, now)
    }

    override suspend fun updateShop(
        id: String,
        draft: ShopDraft,
        now: Long,
    ) = write {
        queries.updateShop(draft.name, draft.chain.code, draft.postalCode.ifEmpty { null }, now, id)
    }

    override suspend fun softDeleteShop(
        id: String,
        now: Long,
    ) = write { queries.softDeleteShop(deleted_at = now, updated_at = now, id = id) }

    override suspend fun restoreShop(
        id: String,
        now: Long,
    ) = write { queries.restoreShop(updated_at = now, id = id) }

    override suspend fun setListShop(
        listId: String,
        shopId: String?,
        now: Long,
    ) = write { queries.setListShop(shop_id = shopId, updated_at = now, id = listId) }

    override fun observePriceBook(): Flow<PriceBook> =
        combine(
            queries.selectProducts(::mapProduct).asFlow().mapToList(dispatcher),
            queries.selectPrices(::mapPrice).asFlow().mapToList(dispatcher),
        ) { products, prices -> PriceBook(products, prices) }

    override suspend fun insertPrice(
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
    ): String =
        withContext(dispatcher) {
            // One transaction: a price never points to a product that was not saved.
            queries.transactionWithResult {
                storePrice(
                    newProductId,
                    productName,
                    group,
                    priceId,
                    shopId,
                    amountCents,
                    boughtOn,
                    source,
                    unit,
                    null,
                    now,
                )
            }
        }

    override suspend fun findReceipt(
        shopId: String?,
        boughtOn: LocalDate,
        totalCents: Int,
    ): String? =
        withContext(dispatcher) {
            queries.selectReceiptId(shopId, boughtOn.toString(), totalCents.toLong()).executeAsOneOrNull()
        }

    override suspend fun loadReceiptAliases(): List<ReceiptAlias> =
        withContext(dispatcher) {
            queries.selectReceiptAliases().executeAsList().mapNotNull { row ->
                // A bucket this version does not know is ignored: the line then stays as printed.
                val bucket = LineBucket.entries.firstOrNull { it.name == row.bucket } ?: return@mapNotNull null
                val tidy =
                    Tidy(row.name, row.group_name, PackSize.of(row.pack_amount, PackUnit.fromCode(row.pack_unit)))
                ReceiptAlias(row.printed_name, bucket, tidy.takeIf { bucket == LineBucket.TIDY })
            }
        }

    override suspend fun insertReceipt(
        receiptId: String,
        shopId: String?,
        boughtOn: LocalDate,
        totalCents: Int,
        rows: List<ReceiptPriceRow>,
        newId: () -> String,
        now: Long,
        aliases: AliasChanges,
    ) = write {
        // One transaction: a receipt is stored with all its prices or not at all.
        queries.transaction {
            queries.insertReceipt(receiptId, shopId, boughtOn.toString(), totalCents.toLong(), now, now)
            rows.forEach { row ->
                storePrice(
                    newId(),
                    row.productName,
                    row.group,
                    newId(),
                    shopId,
                    row.amountCents,
                    boughtOn,
                    PriceSource.RECEIPT,
                    row.unit,
                    receiptId,
                    now,
                    row.packSize,
                )
            }
            aliases.forget.forEach { queries.softDeleteReceiptAlias(now, it) }
            aliases.remember.forEach { alias ->
                queries.softDeleteReceiptAlias(now, alias.printedName)
                queries.insertReceiptAlias(
                    newId(),
                    alias.printedName,
                    alias.bucket.name,
                    alias.tidy?.name.orEmpty(),
                    alias.tidy?.group.orEmpty(),
                    alias.tidy?.packSize?.amount,
                    alias.tidy
                        ?.packSize
                        ?.unit
                        ?.code,
                    now,
                    now,
                )
            }
        }
    }

    /**
     * Must run inside a transaction. Reuses the product with this name, or creates it. Returns its id.
     * A product that so far is its own group takes the group given now, so "Remember a price" with the group
     * "Milch" files an imported "Frische Milch" under "Milch" instead of making a second product.
     * A pack size is stored when the product has none yet; one that is already there is never overwritten.
     */
    private fun storePrice(
        newProductId: String,
        productName: String,
        group: String,
        priceId: String,
        shopId: String?,
        amountCents: Int,
        boughtOn: LocalDate,
        source: PriceSource,
        unit: PriceUnit,
        receiptId: String?,
        now: Long,
        packSize: PackSize? = null,
    ): String {
        val existing = queries.selectProductByName(productName).executeAsOneOrNull()
        val productId = existing?.id ?: newProductId
        if (existing == null) {
            queries.insertProduct(productId, productName, group, now, now, packSize?.amount, packSize?.unit?.code)
        } else {
            if (existing.group_name.equals(existing.name, ignoreCase = true) &&
                !group.equals(existing.group_name, ignoreCase = true)
            ) {
                queries.updateProductGroup(group, now, productId)
            }
            if (existing.pack_amount == null && packSize != null) {
                queries.updateProductPack(packSize.amount, packSize.unit.code, now, productId)
            }
        }
        queries.insertPrice(
            priceId,
            productId,
            shopId,
            amountCents.toLong(),
            boughtOn.toString(),
            source.code,
            unit.code,
            now,
            now,
            receiptId,
        )
        return productId
    }

    override suspend fun restoreProduct(
        id: String,
        now: Long,
    ) = write { queries.restoreProduct(now, id) }

    override suspend fun updateProduct(
        id: String,
        name: String,
        group: String,
        packSize: PackSize?,
        now: Long,
    ) = write {
        queries.transaction {
            val clash = queries.selectProductByName(name).executeAsOneOrNull()
            require(clash == null || clash.id == id) { "Another product already has this name" }
            queries.updateProduct(name, group, packSize?.amount, packSize?.unit?.code, now, id)
        }
    }

    override suspend fun softDeleteProduct(
        id: String,
        now: Long,
    ) = write { queries.softDeleteProduct(deleted_at = now, updated_at = now, id = id) }

    override suspend fun softDeletePrice(
        id: String,
        now: Long,
    ) = write { queries.softDeletePrice(deleted_at = now, updated_at = now, id = id) }

    override suspend fun setItemPricing(
        itemId: String,
        productId: String?,
        customPriceCents: Int?,
        now: Long,
    ) = write { queries.setItemPricing(productId, customPriceCents?.toLong(), now, itemId) }

    override fun observeItems(listId: String): Flow<List<ShoppingItem>> =
        queries.selectActiveItems(listId, ::mapItem).asFlow().mapToList(dispatcher)

    override fun observeDeletedItems(listId: String): Flow<List<ShoppingItem>> =
        queries.selectDeletedItems(listId, ::mapItem).asFlow().mapToList(dispatcher)

    override suspend fun loadAllItems(listId: String): List<ShoppingItem> =
        withContext(dispatcher) { queries.selectAllItems(listId, ::mapItem).executeAsList() }

    override suspend fun setSortKeys(
        keys: Map<String, Double>,
        now: Long,
    ) = write {
        queries.transaction {
            keys.forEach { (id, key) -> queries.setItemSortKey(sort_key = key, updated_at = now, id = id) }
        }
    }

    override suspend fun insertItem(
        id: String,
        listId: String,
        draft: ShoppingItemDraft,
        now: Long,
    ) = write {
        queries.insertItem(
            id = id,
            list_id = listId,
            name = draft.name,
            quantity = draft.quantity,
            unit = draft.unit.code,
            created_at = now,
            updated_at = now,
        )
    }

    override suspend fun updateItem(
        id: String,
        draft: ShoppingItemDraft,
        now: Long,
    ) = write {
        queries.updateItem(
            name = draft.name,
            quantity = draft.quantity,
            unit = draft.unit.code,
            updated_at = now,
            id = id,
        )
    }

    override suspend fun changeQuantity(
        id: String,
        delta: Double,
        now: Long,
    ) = write {
        queries.changeItemQuantity(delta = delta, updated_at = now, id = id)
    }

    override suspend fun setChecked(
        id: String,
        checkedAt: Long?,
        now: Long,
    ) = write {
        queries.setItemChecked(checked_at = checkedAt, updated_at = now, id = id)
    }

    override suspend fun softDeleteItem(
        id: String,
        now: Long,
    ) = write {
        queries.softDeleteItem(deleted_at = now, updated_at = now, id = id)
    }

    override suspend fun restoreItems(
        ids: Collection<String>,
        now: Long,
    ) = write {
        queries.restoreItems(updated_at = now, id = ids)
    }

    override suspend fun softDeleteAllItems(
        listId: String,
        now: Long,
    ): List<String> =
        withContext(dispatcher) {
            queries.transactionWithResult {
                val ids = queries.selectActiveItemIds(listId).executeAsList()
                queries.softDeleteActiveItems(deleted_at = now, updated_at = now, list_id = listId)
                ids
            }
        }

    override suspend fun deleteItemForever(id: String) = write { queries.deleteTrashedItem(id) }

    override suspend fun emptyTrash(listId: String) = write { queries.deleteAllTrashedItems(listId) }

    /** Runs a write off the main thread. Unit return keeps the generated query results out of the API. */
    private suspend fun write(block: () -> Unit) = withContext(dispatcher) { block() }
}

private fun mapList(
    id: String,
    name: String,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
    shopId: String?,
    shopName: String?,
    shopChain: String?,
    shopPostalCode: String?,
    shopCreatedAt: Long?,
    shopUpdatedAt: Long?,
    openCount: Long,
    checkedCount: Long,
): ShoppingList =
    ShoppingList(
        id = id,
        name = name,
        openCount = openCount.toInt(),
        checkedCount = checkedCount.toInt(),
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        shop =
            if (shopId == null || shopName == null) {
                null
            } else {
                Shop(
                    id = shopId,
                    name = shopName,
                    chain = ShopChain.fromCode(shopChain.orEmpty()),
                    postalCode = shopPostalCode,
                    createdAt = shopCreatedAt ?: 0,
                    updatedAt = shopUpdatedAt ?: 0,
                    deletedAt = null,
                )
            },
    )

private fun mapShop(
    id: String,
    name: String,
    chain: String,
    postalCode: String?,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
): Shop = Shop(id, name, ShopChain.fromCode(chain), postalCode, createdAt, updatedAt, deletedAt)

private fun mapItem(
    id: String,
    listId: String,
    name: String,
    quantity: Double,
    unit: String,
    checkedAt: Long?,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
    sortKey: Double,
    productId: String?,
    customPriceCents: Long?,
): ShoppingItem =
    ShoppingItem(
        id = id,
        listId = listId,
        name = name,
        quantity = quantity,
        unit = ShoppingUnit.fromCode(unit),
        checkedAt = checkedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        sortKey = sortKey,
        productId = productId,
        customPriceCents = customPriceCents?.toInt(),
    )

private fun mapProduct(
    id: String,
    name: String,
    groupName: String,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
    packAmount: Double?,
    packUnit: String?,
): Product =
    Product(id, name, groupName, createdAt, updatedAt, deletedAt, PackSize.of(packAmount, PackUnit.fromCode(packUnit)))

private fun mapPrice(
    id: String,
    productId: String,
    shopId: String?,
    amountCents: Long,
    boughtOn: String,
    source: String,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
    unit: String,
    receiptId: String?,
): Price =
    Price(
        id = id,
        productId = productId,
        shopId = shopId,
        amountCents = amountCents.toInt(),
        boughtOn = LocalDate.parse(boughtOn),
        source = PriceSource.fromCode(source),
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        unit = PriceUnit.fromCode(unit),
        receiptId = receiptId,
    )
