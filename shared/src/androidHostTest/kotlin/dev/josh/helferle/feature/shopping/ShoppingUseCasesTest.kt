package dev.josh.helferle.feature.shopping

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingItemDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.domain.suggestNames
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShoppingUseCasesTest {
    private var counter = 0
    private var now = 1_000L
    private val ids = IdGenerator { "id-${counter++}" }
    private val time = TimeProvider { now++ }

    private val shopping =
        run {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            HelferleDatabase.Schema.create(driver)
            ShoppingUseCases(SqlDelightShoppingRepository(HelferleDatabase(driver)), ids, time)
        }

    private suspend fun names(listId: String) = shopping.observeItems(listId).first().map { it.name }

    private suspend fun trashNames(listId: String) = shopping.observeTrash(listId).first().map { it.name }

    private suspend fun addItem(
        listId: String,
        name: String,
    ) = shopping.addItem(listId, name).id

    // Shops

    @Test
    fun aShopCanBeAddedUpdatedAndPutOnAList() =
        runTest {
            val list = shopping.addList("Weekly")
            val shop = shopping.addShop(ShopDraft(name = " REWE ", chain = ShopChain.REWE, postalCode = " 68199 "))

            shopping.setListShop(list, shop)

            val saved = shopping.observeShops().first().single()
            assertEquals("REWE", saved.name)
            assertEquals("68199", saved.postalCode)
            assertEquals(
                "REWE · 68199",
                shopping
                    .observeList(list)
                    .first()
                    ?.shop
                    ?.label,
            )

            shopping.updateShop(shop, ShopDraft(name = "Lidl", chain = ShopChain.OTHER))
            val updated = shopping.observeList(list).first()?.shop
            assertEquals("Lidl", updated?.label)
            assertNull(updated?.postalCode)
            assertEquals(ShopChain.OTHER, updated?.chain)
        }

    @Test
    fun aListCanLeaveItsShop() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.setListShop(list, shopping.addShop(ShopDraft(name = "REWE")))

            shopping.setListShop(list, null)

            assertNull(shopping.observeList(list).first()?.shop)
        }

    @Test
    fun aTrashedShopLeavesItsListsAndComesBackWithRestore() =
        runTest {
            val list = shopping.addList("Weekly")
            val shop = shopping.addShop(ShopDraft(name = "REWE"))
            shopping.setListShop(list, shop)

            shopping.deleteShop(shop)
            assertNull(shopping.observeList(list).first()?.shop)
            assertTrue(shopping.observeShops().first().isEmpty())

            shopping.restoreShop(shop)
            assertEquals(
                "REWE",
                shopping
                    .observeList(list)
                    .first()
                    ?.shop
                    ?.name,
            )
        }

    @Test
    fun aShopNeedsANameAndAFiveDigitPostalCode() =
        runTest {
            assertFailsWith<IllegalArgumentException> { shopping.addShop(ShopDraft(name = "  ")) }
            listOf("1234", "123456", "12a45").forEach { code ->
                assertFailsWith<IllegalArgumentException> {
                    shopping.addShop(
                        ShopDraft(name = "REWE", postalCode = code),
                    )
                }
            }
            assertTrue(shopping.observeShops().first().isEmpty())
        }

    // Order
    @Test
    fun movedItemsKeepTheirPlaceAndNewOnesGoToTheEnd() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk")
            addItem(list, "Bread")
            val eggs = addItem(list, "Eggs")

            shopping.moveItem(list, eggs, afterId = null)
            shopping.moveItem(list, milk, afterId = eggs)
            addItem(list, "Salt")

            assertEquals(listOf("Eggs", "Milk", "Bread", "Salt"), names(list))
        }

    @Test
    fun uncheckedItemReturnsToItsPlace() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk")
            addItem(list, "Bread")

            shopping.setChecked(milk, true)
            shopping.setChecked(milk, false)

            assertEquals(listOf("Milk", "Bread"), names(list))
        }

    @Test
    fun anItemFromTheMemoryGoesToTheEnd() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk")
            addItem(list, "Bread")

            shopping.deleteItem(milk)
            addItem(list, "Milk")

            assertEquals(listOf("Bread", "Milk"), names(list))
        }

    // Lists

    @Test
    fun addedListIsTrimmedAndCounted() =
        runTest {
            val list = shopping.addList("  Weekly  ")
            addItem(list, "Milk")
            val bread = addItem(list, "Bread")
            shopping.setChecked(bread, true)

            val saved = shopping.observeLists().first().single()
            assertEquals("Weekly", saved.name)
            assertEquals(1, saved.openCount)
            assertEquals(1, saved.checkedCount)
        }

    @Test
    fun blankListNameIsRejected() =
        runTest {
            assertFailsWith<IllegalArgumentException> { shopping.addList("   ") }
            val list = shopping.addList("Weekly")
            assertFailsWith<IllegalArgumentException> { shopping.renameList(list, " ") }
        }

    @Test
    fun renameList() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.renameList(list, "Discount market")
            assertEquals("Discount market", shopping.observeList(list).first()?.name)
        }

    @Test
    fun deletedListMovesToTrashAndRestoresWithItems() =
        runTest {
            val list = shopping.addList("Weekly")
            addItem(list, "Milk")

            shopping.deleteList(list)
            assertTrue(shopping.observeLists().first().isEmpty())
            assertEquals(listOf("Weekly"), shopping.observeDeletedLists().first().map { it.name })

            shopping.restoreList(list)
            assertEquals(listOf("Weekly"), shopping.observeLists().first().map { it.name })
            assertEquals(listOf("Milk"), names(list))
        }

    @Test
    fun deleteListForeverRemovesItsItemsAndIgnoresActiveLists() =
        runTest {
            val keep = shopping.addList("Keep")
            val gone = shopping.addList("Gone")
            addItem(keep, "Milk")
            addItem(gone, "Bread")

            shopping.deleteListForever(keep) // active: must do nothing
            assertEquals(listOf("Milk"), names(keep))

            shopping.deleteList(gone)
            shopping.deleteListForever(gone)
            assertTrue(shopping.observeDeletedLists().first().isEmpty())
            assertTrue(names(gone).isEmpty())
            assertNull(shopping.observeList(gone).first())
        }

    // Items

    @Test
    fun addedItemIsTrimmedWithDefaults() =
        runTest {
            val list = shopping.addList("Weekly")
            addItem(list, "  Apples ")
            val item = shopping.observeItems(list).first().single()
            assertEquals("Apples", item.name)
            assertEquals(1.0, item.quantity)
            assertEquals(ShoppingUnit.PCS, item.unit)
        }

    @Test
    fun invalidItemsAreRejected() =
        runTest {
            val list = shopping.addList("Weekly")
            assertFailsWith<IllegalArgumentException> { addItem(list, " ") }
            assertFailsWith<IllegalArgumentException> {
                shopping.addItem(list, "Milk", quantity = 0.0)
            }
            assertFailsWith<IllegalArgumentException> {
                shopping.addItem(list, "Milk", quantity = -1.0)
            }
        }

    @Test
    fun updateItemChangesQuantityAndUnit() =
        runTest {
            val list = shopping.addList("Weekly")
            val id = addItem(list, "Flour")
            shopping.updateItem(id, ShoppingItemDraft("Flour", quantity = 0.5, unit = ShoppingUnit.KG))
            val item = shopping.observeItems(list).first().single()
            assertEquals(0.5, item.quantity)
            assertEquals(ShoppingUnit.KG, item.unit)
        }

    @Test
    fun plusAndMinusChangeTheAmountButNeverToZero() =
        runTest {
            val list = shopping.addList("Weekly")
            val eggs = addItem(list, "Eggs")

            suspend fun amount() =
                shopping
                    .observeItems(list)
                    .first()
                    .single()
                    .quantity

            shopping.changeQuantity(eggs, 1.0)
            shopping.changeQuantity(eggs, 1.0)
            assertEquals(3.0, amount())

            shopping.changeQuantity(eggs, -1.0)
            assertEquals(2.0, amount())

            shopping.changeQuantity(eggs, -1.0)
            shopping.changeQuantity(eggs, -1.0) // would be 0: ignored
            assertEquals(1.0, amount())
        }

    @Test
    fun checkedItemsSortLastAndUncheckGoesBack() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk")
            addItem(list, "Bread")
            addItem(list, "Eggs")

            shopping.setChecked(milk, true)
            assertEquals(listOf("Bread", "Eggs", "Milk"), names(list))

            shopping.setChecked(milk, false)
            assertEquals(listOf("Milk", "Bread", "Eggs"), names(list))
        }

    @Test
    fun itemsStayInTheirOwnList() =
        runTest {
            val a = shopping.addList("A")
            val b = shopping.addList("B")
            addItem(a, "Milk")
            addItem(b, "Nails")
            assertEquals(listOf("Milk"), names(a))
            assertEquals(listOf("Nails"), names(b))
        }

    @Test
    fun deletedItemCanBeRestored() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk")
            shopping.deleteItem(milk)
            assertEquals(listOf("Milk"), trashNames(list))
            shopping.restoreItems(list, listOf(milk))
            assertEquals(listOf("Milk"), names(list))
            assertTrue(trashNames(list).isEmpty())
        }

    @Test
    fun finishShoppingClearsTheWholeListButNoOtherAndCanBeUndone() =
        runTest {
            val list = shopping.addList("Weekly")
            val other = shopping.addList("Other")
            val milk = addItem(list, "Milk")
            val bread = addItem(list, "Bread")
            val eggs = addItem(list, "Eggs") // not checked: goes too
            val nails = addItem(other, "Nails")
            listOf(milk, bread, nails).forEach { shopping.setChecked(it, true) }

            val trashed = shopping.finishShopping(list)

            assertEquals(setOf(milk, bread, eggs), trashed.toSet())
            assertTrue(names(list).isEmpty())
            assertEquals(setOf("Milk", "Bread", "Eggs"), trashNames(list).toSet())
            assertEquals(listOf("Nails"), names(other))

            shopping.restoreItems(list, trashed)
            assertEquals(listOf("Eggs", "Bread", "Milk"), names(list)) // checked state is kept
        }

    @Test
    fun finishShoppingOnEmptyListDoesNothing() =
        runTest {
            val list = shopping.addList("Weekly")
            assertTrue(shopping.finishShopping(list).isEmpty())
            shopping.restoreItems(list, emptyList()) // must not fail
            assertTrue(names(list).isEmpty())
        }

    @Test
    fun deleteItemForeverIgnoresActiveItems() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk")
            shopping.deleteItemForever(list, milk)
            assertEquals(listOf("Milk"), names(list))

            shopping.deleteItem(milk)
            shopping.deleteItemForever(list, milk)
            assertTrue(trashNames(list).isEmpty())
        }

    @Test
    fun emptyTrashOnlyTouchesOneList() =
        runTest {
            val a = shopping.addList("A")
            val b = shopping.addList("B")
            val milk = addItem(a, "Milk")
            val nails = addItem(b, "Nails")
            addItem(a, "Bread")
            shopping.deleteItem(milk)
            shopping.deleteItem(nails)

            shopping.emptyTrash(a)

            assertTrue(trashNames(a).isEmpty())
            assertEquals(listOf("Bread"), names(a))
            assertEquals(listOf("Nails"), trashNames(b))
        }

    // Memory

    private suspend fun item(listId: String) = shopping.observeItems(listId).first().single()

    @Test
    fun addingAnOpenNameRaisesTheAmountAndUnchecks() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk 3.8")
            shopping.setChecked(milk, true)

            assertEquals(milk, addItem(list, "  milk   3.8 "))

            assertEquals("Milk 3.8", item(list).name)
            assertEquals(2.0, item(list).quantity)
            assertTrue(!item(list).checked)
        }

    @Test
    fun aRememberedItemComesBackWithSpellingAndUnitButAmountOne() =
        runTest {
            val list = shopping.addList("Weekly")
            val oil = addItem(list, "Öl")
            shopping.updateItem(oil, ShoppingItemDraft("Öl", quantity = 3.0, unit = ShoppingUnit.L))
            shopping.deleteItem(oil)

            assertEquals(oil, addItem(list, "öl"))

            assertEquals("Öl", item(list).name)
            assertEquals(ShoppingUnit.L, item(list).unit)
            assertEquals(1.0, item(list).quantity)
            assertTrue(trashNames(list).isEmpty())
        }

    @Test
    fun anotherUnitForAnOpenItemIsRejectedAndTyposAreOtherItems() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Milk", quantity = 1.0, unit = ShoppingUnit.L)

            assertFailsWith<IllegalArgumentException> { shopping.addItem(list, "milk", unit = ShoppingUnit.KG) }
            addItem(list, "Mikl")

            assertEquals(listOf("Milk", "Mikl"), names(list))
        }

    @Test
    fun undoingAnAddRestoresWhatWasThere() =
        runTest {
            val list = shopping.addList("Weekly")
            val first = shopping.addItem(list, "Milk")
            val again = shopping.addItem(list, "Milk", quantity = 2.0)

            shopping.undoAddItem(list, again)
            assertEquals(1.0, item(list).quantity)

            shopping.undoAddItem(list, first)
            assertTrue(names(list).isEmpty())

            val revived = shopping.addItem(list, "Milk")
            shopping.undoAddItem(list, revived)
            assertTrue(names(list).isEmpty())
            assertEquals(listOf("Milk"), trashNames(list))
        }

    @Test
    fun theTrashShowsEachNameOnceAndForgetsAllOfThem() =
        runTest {
            val list = shopping.addList("Weekly")
            val milk = addItem(list, "Milk")
            val bread = addItem(list, "Bread")
            // Two rows with one name can only come from renaming.
            shopping.updateItem(bread, ShoppingItemDraft("milk"))
            shopping.deleteItem(milk)
            assertTrue(trashNames(list).isEmpty()) // still on the list

            shopping.restoreItems(list, listOf(milk))
            assertEquals(listOf("milk"), names(list)) // no second one

            shopping.deleteItem(bread)
            val entry = shopping.observeTrash(list).first().single()

            shopping.deleteItemForever(list, entry.id)
            assertTrue(trashNames(list).isEmpty())
        }

    @Test
    fun suggestionsMatchTheStartOfAWord() =
        runTest {
            val list = shopping.addList("Weekly")
            listOf("Milk 3.8", "Oat milk", "Almonds").forEach { shopping.deleteItem(addItem(list, it)) }
            val memory = shopping.observeTrash(list).first()

            assertEquals(listOf("Oat milk", "Milk 3.8"), suggestNames(memory, "mil"))
            assertEquals(emptyList(), suggestNames(memory, "ilk"))
            assertEquals(emptyList(), suggestNames(memory, " "))
        }
}
