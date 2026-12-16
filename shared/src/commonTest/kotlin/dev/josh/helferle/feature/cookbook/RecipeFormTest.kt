package dev.josh.helferle.feature.cookbook

import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.Nutrition
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.cookbook.ui.IngredientRow
import dev.josh.helferle.feature.cookbook.ui.RecipeForm
import dev.josh.helferle.feature.cookbook.ui.matching
import dev.josh.helferle.feature.cookbook.ui.toForm
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class RecipeFormTest {
    @Test
    fun aCommaIsADecimalPoint() {
        val draft = RecipeForm(name = "Brot", ingredients = listOf(IngredientRow("a", "Mehl", "1,5", RecipeUnit.KG)))

        assertEquals(listOf(Ingredient("Mehl", 1.5, RecipeUnit.KG)), draft.toDraft().ingredients)
    }

    @Test
    fun emptyRowsAreDroppedAndAnEmptyAmountMeansToTaste() {
        val form =
            RecipeForm(name = "Brot", ingredients = listOf(IngredientRow("a", "Salz"), IngredientRow("b")))

        val ingredient = form.toDraft().ingredients.single()
        assertEquals("Salz", ingredient.name)
        assertNull(ingredient.amount)
    }

    @Test
    fun unreadableInputIsRejected() {
        listOf(
            RecipeForm(name = "Brot", servings = ""),
            RecipeForm(name = "Brot", minutes = "bald"),
            RecipeForm(name = "Brot", kcal = "viel"),
            RecipeForm(name = "Brot", ingredients = listOf(IngredientRow("a", "Mehl", "etwas"))),
            // An amount without a name is a mistake, not an empty row.
            RecipeForm(name = "Brot", ingredients = listOf(IngredientRow("a", "", "200"))),
        ).forEach { assertFailsWith<IllegalArgumentException> { it.toDraft() } }
    }

    private val recipe =
        Recipe(
            id = "r",
            name = "Porridge",
            servings = 2,
            minutes = 10,
            steps = listOf("Kochen", "Essen"),
            nutrition = Nutrition(kcal = 420, fat = 12),
            ingredients = listOf(Ingredient("Haferflocken", 120.0, RecipeUnit.G), Ingredient("Salz")),
            createdAt = 1,
            updatedAt = 1,
            deletedAt = null,
        )

    @Test
    fun openingAndSavingWithoutChangesKeepsTheRecipe() {
        var key = 0
        assertEquals(recipe.toDraft(), recipe.toForm { "${key++}" }.toDraft())
    }

    @Test
    fun searchLooksAtNamesAndIngredients() {
        val all = listOf(recipe, recipe.copy(id = "t", name = "Toast", ingredients = emptyList()))

        assertEquals(listOf("r"), all.matching("hafer").map { it.id })
        assertEquals(listOf("t"), all.matching(" toa ").map { it.id })
        assertEquals(all, all.matching(""))
    }
}
