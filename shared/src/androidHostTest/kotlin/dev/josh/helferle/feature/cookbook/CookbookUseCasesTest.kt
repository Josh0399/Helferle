package dev.josh.helferle.feature.cookbook

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.cookbook.data.SqlDelightRecipeRepository
import dev.josh.helferle.feature.cookbook.domain.CookbookUseCases
import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CookbookUseCasesTest {
    private var now = 1_000L
    private val database =
        HelferleDatabase(
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) },
        )
    private val cookbook =
        CookbookUseCases(SqlDelightRecipeRepository(database), RandomIdGenerator, TimeProvider { now++ })

    private val porridge =
        RecipeDraft(
            name = "Porridge",
            servings = 2,
            minutes = 10,
            steps = listOf("Boil the milk", "Stir in the oats"),
            nutrition = Nutrition(kcal = 420, protein = 16, carbs = 60, fat = 12),
            ingredients =
                listOf(
                    Ingredient("Haferflocken", 120.0, RecipeUnit.G),
                    Ingredient("Milch", 400.0, RecipeUnit.ML),
                    Ingredient("Salz"),
                ),
        )

    @Test
    fun aRecipeComesBackAsItWasSaved() =
        runTest {
            val id = cookbook.add(porridge)

            assertEquals(porridge, cookbook.find(id)?.toDraft())
        }

    @Test
    fun anEditReplacesTheIngredients() =
        runTest {
            val id = cookbook.add(porridge)
            val changed = porridge.copy(ingredients = listOf(Ingredient("Banane", 1.0, RecipeUnit.PCS)), minutes = null)

            cookbook.update(id, changed)

            assertEquals(changed, cookbook.find(id)?.toDraft())
        }

    @Test
    fun textIsCleanedAndEmptyStepsAreDropped() =
        runTest {
            val id = cookbook.add(RecipeDraft(name = "  Toast ", steps = listOf(" Toast it ", "", "Eat\nit")))

            val saved = cookbook.find(id)!!
            assertEquals("Toast", saved.name)
            assertEquals(listOf("Toast it", "Eat", "it"), saved.steps)
        }

    @Test
    fun invalidRecipesAreNotSaved() =
        runTest {
            listOf(
                RecipeDraft(name = " "),
                porridge.copy(servings = 0),
                porridge.copy(minutes = 0),
                porridge.copy(nutrition = Nutrition(kcal = -1)),
                porridge.copy(ingredients = listOf(Ingredient(" "))),
                porridge.copy(ingredients = listOf(Ingredient("Milch", -5.0))),
            ).forEach { draft -> assertFailsWith<IllegalArgumentException> { cookbook.add(draft) } }

            assertTrue(cookbook.observeRecipes().first().isEmpty())
        }

    @Test
    fun recipesAreSortedByNameIgnoringCase() =
        runTest {
            listOf("Zucchini", "apple pie", "Bolognese").forEach { cookbook.add(RecipeDraft(name = it)) }

            assertEquals(
                listOf("apple pie", "Bolognese", "Zucchini"),
                cookbook.observeRecipes().first().map { it.name },
            )
        }

    @Test
    fun aDeletedRecipeComesBackWithItsIngredients() =
        runTest {
            val id = cookbook.add(porridge)

            cookbook.delete(id)
            assertTrue(cookbook.observeRecipes().first().isEmpty())
            assertEquals(listOf(id), cookbook.observeTrash().first().map { it.id })

            cookbook.restore(id)
            assertEquals(porridge, cookbook.find(id)?.toDraft())
        }

    @Test
    fun deleteForeverOnlyTouchesTheTrash() =
        runTest {
            val id = cookbook.add(porridge)

            cookbook.deleteForever(id)
            assertEquals(porridge, cookbook.find(id)?.toDraft())

            cookbook.delete(id)
            cookbook.deleteForever(id)
            assertTrue(cookbook.observeTrash().first().isEmpty())
            assertTrue(
                database.cookbookQueries
                    .selectIngredients()
                    .executeAsList()
                    .isEmpty(),
            )
        }

    @Test
    fun emptyTrashKeepsActiveRecipes() =
        runTest {
            val kept = cookbook.add(porridge)
            cookbook.delete(cookbook.add(RecipeDraft(name = "Toast")))

            cookbook.emptyTrash()

            assertTrue(cookbook.observeTrash().first().isEmpty())
            assertEquals(listOf(kept), cookbook.observeRecipes().first().map { it.id })
        }
}
