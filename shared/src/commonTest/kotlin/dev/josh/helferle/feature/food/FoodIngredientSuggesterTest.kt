package dev.josh.helferle.feature.food

import dev.josh.helferle.feature.food.catalog.BlsCatalog
import dev.josh.helferle.feature.food.catalog.FoodIngredientSuggester
import dev.josh.helferle.feature.food.domain.Food
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodValues
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FoodIngredientSuggesterTest {
    private val catalog =
        BlsCatalog.parse(
            """
            B100000;Hafer Flocken;372;13.5;58.7;7.0
            B100001;Haferdrink;45;1.0;7.5;1.5
            C200000;Zwiebel roh;28;1.2;4.9;0.3
            """.trimIndent(),
        )

    private val own =
        listOf(
            Food("1", FoodDraft("Haferflocken Bio", FoodValues(360.0, 12.0, 60.0, 7.0))),
            Food("2", FoodDraft("Milch", FoodValues(64.0, 3.3, 4.8, 3.6))),
        )

    private val suggester = FoodIngredientSuggester({ own }, { catalog })

    @Test
    fun ownFoodsComeFirstThenBasicFoods() =
        runTest {
            val found = suggester.suggest("hafer")
            assertEquals("Haferflocken Bio", found.first().name)
            assertTrue(found.map { it.name }.containsAll(listOf("Hafer Flocken", "Haferdrink")))
            assertEquals("360 kcal · P 12 C 60 F 7 / 100 g", found.first().hint)
        }

    @Test
    fun shortOrUnknownTextFindsNothing() =
        runTest {
            assertTrue(suggester.suggest("h").isEmpty())
            assertTrue(suggester.suggest("   ").isEmpty())
            assertTrue(suggester.suggest("xyzzy").isEmpty())
        }

    @Test
    fun umlautsAndCaseAreIgnored() =
        runTest {
            assertEquals(listOf("Zwiebel roh"), suggester.suggest("ZWIEBEL").map { it.name })
        }
}
