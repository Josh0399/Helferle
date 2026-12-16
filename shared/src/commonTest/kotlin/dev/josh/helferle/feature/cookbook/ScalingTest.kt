package dev.josh.helferle.feature.cookbook

import dev.josh.helferle.feature.cookbook.domain.Ingredient
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import dev.josh.helferle.feature.cookbook.domain.scaledAmount
import kotlin.test.Test
import kotlin.test.assertEquals

class ScalingTest {
    private fun scaled(
        amount: Double?,
        unit: RecipeUnit,
        from: Int,
        to: Int,
    ) = scaledAmount(Ingredient("x", amount, unit), from, to)

    @Test
    fun amountsFollowThePortions() {
        assertEquals("750 g", scaled(500.0, RecipeUnit.G, from = 2, to = 3))
        assertEquals("100 ml", scaled(400.0, RecipeUnit.ML, from = 4, to = 1))
        assertEquals("250 g", scaled(250.0, RecipeUnit.G, from = 3, to = 3))
    }

    @Test
    fun largeAmountsAreShownInTheBiggerUnit() {
        assertEquals("1.5 kg", scaled(500.0, RecipeUnit.G, from = 2, to = 6))
        assertEquals("1 L", scaled(500.0, RecipeUnit.ML, from = 2, to = 4))
    }

    @Test
    fun smallAmountsAreShownInTheSmallerUnit() {
        assertEquals("500 g", scaled(0.5, RecipeUnit.KG, from = 2, to = 2))
        assertEquals("250 ml", scaled(1.0, RecipeUnit.L, from = 4, to = 1))
    }

    @Test
    fun roundingNeverShowsAThousandOfTheSmallUnit() {
        assertEquals("1 kg", scaled(999.7, RecipeUnit.G, from = 1, to = 1))
    }

    @Test
    fun tinyWeightsKeepOneDecimal() {
        assertEquals("2.3 g", scaled(7.0, RecipeUnit.G, from = 3, to = 1))
    }

    @Test
    fun countedThingsGoInQuarters() {
        assertEquals("1.25 pcs", scaled(4.0, RecipeUnit.PCS, from = 3, to = 1))
        assertEquals("1.5 EL", scaled(1.0, RecipeUnit.TABLESPOON, from = 2, to = 3))
    }

    @Test
    fun countedThingsNeverDisappear() {
        assertEquals("0.25 Prise", scaled(1.0, RecipeUnit.PINCH, from = 20, to = 1))
    }

    @Test
    fun noAmountStaysEmpty() {
        assertEquals("", scaled(null, RecipeUnit.G, from = 2, to = 8))
    }
}
