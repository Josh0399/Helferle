package dev.josh.helferle.feature.shopping

import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.formatQuantity
import dev.josh.helferle.feature.shopping.domain.parseQuantity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class QuantityTest {
    @Test
    fun wholeNumbersHaveNoDecimals() {
        assertEquals("1 pcs", formatQuantity(1.0, ShoppingUnit.PCS))
        assertEquals("500 g", formatQuantity(500.0, ShoppingUnit.G))
    }

    @Test
    fun decimalsDropTrailingZeros() {
        assertEquals("0.5 kg", formatQuantity(0.5, ShoppingUnit.KG))
        assertEquals("2.25 L", formatQuantity(2.25, ShoppingUnit.L))
        assertEquals("0.333 L", formatQuantity(1.0 / 3, ShoppingUnit.L))
        assertEquals("1.05 kg", formatQuantity(1.05, ShoppingUnit.KG))
    }

    @Test
    fun moreThanAThousandIsShownInTheLargerUnit() {
        assertEquals("1.2 kg", formatQuantity(1240.0, ShoppingUnit.G))
        assertEquals("1.3 L", formatQuantity(1260.0, ShoppingUnit.ML))
        assertEquals("1.3 kg", formatQuantity(1250.0, ShoppingUnit.G))
        assertEquals("1 kg", formatQuantity(1001.0, ShoppingUnit.G))
        assertEquals("12 kg", formatQuantity(12000.0, ShoppingUnit.G))
    }

    @Test
    fun upToAThousandStaysAsEntered() {
        assertEquals("800 g", formatQuantity(800.0, ShoppingUnit.G))
        assertEquals("1000 g", formatQuantity(1000.0, ShoppingUnit.G))
        assertEquals("1000 ml", formatQuantity(1000.0, ShoppingUnit.ML))
        assertEquals("1500 pcs", formatQuantity(1500.0, ShoppingUnit.PCS))
    }

    @Test
    fun gramsAndMillilitresStepByAHundred() {
        assertEquals(100.0, ShoppingUnit.G.step)
        assertEquals(100.0, ShoppingUnit.ML.step)
        assertEquals(1.0, ShoppingUnit.PCS.step)
        assertEquals(1.0, ShoppingUnit.KG.step)
    }

    @Test
    fun parseAcceptsDotAndComma() {
        assertEquals(0.5, parseQuantity("0,5"))
        assertEquals(2.0, parseQuantity(" 2 "))
        assertEquals(1.5, parseQuantity("1.5"))
    }

    @Test
    fun parseRejectsNonPositiveAndGarbage() {
        assertNull(parseQuantity("0"))
        assertNull(parseQuantity("-1"))
        assertNull(parseQuantity("abc"))
        assertNull(parseQuantity(""))
        assertNull(parseQuantity("NaN"))
    }

    @Test
    fun unknownUnitCodeFallsBackToPieces() {
        assertEquals(ShoppingUnit.KG, ShoppingUnit.fromCode("kg"))
        assertEquals(ShoppingUnit.PCS, ShoppingUnit.fromCode("bushel"))
    }
}
