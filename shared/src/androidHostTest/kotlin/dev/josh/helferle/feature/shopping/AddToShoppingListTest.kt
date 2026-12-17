package dev.josh.helferle.feature.shopping

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.cookbook.domain.shoppingNeeds
import dev.josh.helferle.feature.shopping.data.SqlDelightShoppingRepository
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.ShoppingUseCases
import dev.josh.helferle.feature.shopping.domain.WantedItem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AddToShoppingListTest {
    private var now = 1_000L
    private val database =
        HelferleDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) },
        )
    private val shopping =
        ShoppingUseCases(SqlDelightShoppingRepository(database), RandomIdGenerator, TimeProvider { now++ })

    private suspend fun contents(listId: String) =
        shopping.observeItems(listId).first().associate { it.name to (it.quantity to it.unit) }

    private fun grams(
        name: String,
        amount: Double,
    ) = WantedItem(name, amount, ShoppingUnit.G)

    @Test
    fun aMissingItemIsAddedWithItsAmount() =
        runTest {
            val list = shopping.addList("Weekly")

            shopping.addToList(list, listOf(grams("Mehl", 500.0)))

            assertEquals(mapOf("Mehl" to (500.0 to ShoppingUnit.G)), contents(list))
        }

    @Test
    fun gramsAreAddedToKilos() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Mehl", 1.0, ShoppingUnit.KG)

            shopping.addToList(list, listOf(grams("mehl", 500.0)))

            assertEquals(mapOf("Mehl" to (1.5 to ShoppingUnit.KG)), contents(list))
        }

    @Test
    fun litresAreAddedToMillilitres() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Milch", 200.0, ShoppingUnit.ML)

            shopping.addToList(list, listOf(WantedItem("Milch", 0.5, ShoppingUnit.L)))

            assertEquals(mapOf("Milch" to (700.0 to ShoppingUnit.ML)), contents(list))
        }

    @Test
    fun unitsThatDoNotConvertLeaveTheItemAlone() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Paprika", 2.0, ShoppingUnit.PCS)

            val added = shopping.addToList(list, listOf(grams("Paprika", 300.0)))

            assertEquals(emptyList(), added)
            assertEquals(mapOf("Paprika" to (2.0 to ShoppingUnit.PCS)), contents(list))
        }

    @Test
    fun withoutAnAmountAMissingItemIsOnePieceAndAnExistingOneStays() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Salz", 1.0, ShoppingUnit.PACK)

            shopping.addToList(list, listOf(WantedItem("Öl"), WantedItem("Salz")))

            assertEquals(
                mapOf("Salz" to (1.0 to ShoppingUnit.PACK), "Öl" to (1.0 to ShoppingUnit.PCS)),
                contents(list),
            )
        }

    @Test
    fun aRememberedItemComesBackInTheUnitThatIsNeeded() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.deleteItem(shopping.addItem(list, "Butter", 1.0, ShoppingUnit.PACK).id)

            shopping.addToList(list, listOf(grams("Butter", 250.0)))

            assertEquals(mapOf("Butter" to (250.0 to ShoppingUnit.G)), contents(list))
        }

    @Test
    fun oneUndoTakesEverythingBackEvenWhenANameIsWantedTwice() =
        runTest {
            val list = shopping.addList("Weekly")
            shopping.addItem(list, "Mehl", 1.0, ShoppingUnit.KG)

            val wanted = listOf(grams("Butter", 50.0), grams("Mehl", 500.0), grams("Butter", 20.0))
            val added = shopping.addToList(list, wanted)
            assertEquals(70.0 to ShoppingUnit.G, contents(list)["Butter"])

            shopping.addToList.undo(list, added)

            assertEquals(mapOf("Mehl" to (1.0 to ShoppingUnit.KG)), contents(list))
        }

    @Test
    fun aRecipeIsScaledToWhatCanBeBought() {
        val recipe =
            Recipe(
                id = "r",
                name = "Pfannkuchen",
                servings = 2,
                minutes = null,
                steps = emptyList(),
                nutrition = Nutrition(),
                ingredients =
                    listOf(
                        Ingredient("Eier", 3.0, RecipeUnit.PCS),
                        Ingredient("Milch", 0.5, RecipeUnit.L),
                        Ingredient("Öl", 2.0, RecipeUnit.TABLESPOON),
                        Ingredient("Salz"),
                    ),
                createdAt = 1,
                updatedAt = 1,
                deletedAt = null,
            )

        assertEquals(
            listOf(
                WantedItem("Eier", 5.0, ShoppingUnit.PCS),
                WantedItem("Milch", 0.75, ShoppingUnit.L),
                WantedItem("Öl"),
                WantedItem("Salz"),
            ),
            recipe.shoppingNeeds(servings = 3),
        )
    }
}
