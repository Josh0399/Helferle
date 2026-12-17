package dev.josh.helferle.feature.food.label

import dev.josh.helferle.feature.food.domain.FoodUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LabelParserTest {
    private fun parse(text: String) = parseLabel(text.trimIndent().lines())

    @Test
    fun germanLabel() {
        val values =
            parse(
                """
                Nährwerte je 100 g
                Brennwert 272 kJ / 64 kcal
                Fett 0,5 g
                davon gesättigte Fettsäuren 0,3 g
                Kohlenhydrate 4,0 g
                davon Zucker 3,9 g
                Eiweiß 11 g
                Salz 0,1 g
                """,
            )
        assertEquals(LabelValues(64.0, 11.0, 4.0, 0.5, FoodUnit.G), values)
    }

    @Test
    fun englishLabel() {
        val values =
            parse(
                """
                Per 100 g
                Energy 1550 kJ / 370 kcal
                Fat 7 g
                Carbohydrate 60 g
                Protein 13.5 g
                """,
            )
        assertEquals(LabelValues(370.0, 13.5, 60.0, 7.0, FoodUnit.G), values)
    }

    @Test
    fun kjIsConvertedWhenThereIsNoKcal() {
        assertEquals(250.0, parse("pro 100 g\nEnergie 1.046 kJ").kcal)
    }

    @Test
    fun unitsInTheHeadOfTheRow() {
        assertEquals(250.0, parse("pro 100 g\nEnergie (kJ/kcal) 1046/250").kcal)
    }

    @Test
    fun per100ColumnFirst() {
        val values =
            parse(
                """
                pro 100 g pro Portion (40 g)
                Energie 1550 kJ / 370 kcal 620 kJ / 148 kcal
                Fett 7,0 g 2,8 g
                Eiweiß 13 g 5,2 g
                """,
            )
        assertEquals(370.0, values.kcal)
        assertEquals(7.0, values.fat)
        assertEquals(13.0, values.protein)
    }

    @Test
    fun portionColumnFirst() {
        val values =
            parse(
                """
                pro Portion pro 100 g
                Energie 148 kcal 370 kcal
                Fett 2,8 g 7,0 g
                """,
            )
        assertEquals(370.0, values.kcal)
        assertEquals(7.0, values.fat)
    }

    @Test
    fun onlyPerPortionIsNotUsed() {
        assertTrue(parse("Per serving\nEnergy 148 kcal\nFat 2.8 g").empty)
    }

    @Test
    fun drinkIsPer100Ml() {
        assertEquals(FoodUnit.ML, parse("je 100 ml\nBrennwert 180 kJ / 42 kcal").unit)
    }

    @Test
    fun lessThan() {
        assertEquals(0.0, parse("pro 100 g\nFett <0,5 g").fat)
    }

    @Test
    fun aMissingMacroStaysNull() {
        val values = parse("pro 100 g\nBrennwert 64 kcal\nEiweiß 11 g")
        assertNull(values.carbs)
        assertNull(values.fat)
    }

    @Test
    fun percentagesAndTheReferenceIntakeAreIgnored() {
        val values =
            parse(
                """
                pro 100 g
                Referenzmenge (8400 kJ / 2000 kcal)
                Brennwert 250 kcal
                Fett 10% 7 g
                """,
            )
        assertEquals(250.0, values.kcal)
        assertEquals(7.0, values.fat)
    }

    @Test
    fun oliveOil() {
        val values =
            parse(
                """
                pro 100 ml
                Brennwert 3404 kJ / 828 kcal
                Fett 92 g
                Kohlenhydrate O g
                Eiweiß <0,1 g
                """,
            )
        assertEquals(LabelValues(828.0, 0.0, 0.0, 92.0, FoodUnit.ML), values)
    }

    @Test
    fun aLooseNineIsTheUnit() {
        val values = parse("pro 100 g pro Portion\nFett 7,0 9 2,8 9")
        assertEquals(7.0, values.fat)
    }

    @Test
    fun aGluedNineIsTheUnitAndMarksTheReading() {
        listOf("Fett 39" to 3.0, "Fett 3,59" to 3.5, "Fett 09" to 0.0).forEach { (row, fat) ->
            val values = parse("pro 100 g\n$row")
            assertEquals(fat, values.fat, row)
            assertTrue(values.suspicious, row)
        }
    }

    @Test
    fun aNineWithItsUnitIsKept() {
        assertEquals(39.0, parse("pro 100 g\nFett 39 g").fat)
        assertEquals(19.0, parse("pro 100 g\nFett (g) 19").fat)
    }

    @Test
    fun macrosThatDoNotFitTheCaloriesAreSuspicious() {
        assertTrue(LabelValues(kcal = 100.0, protein = 10.0, carbs = 10.0, fat = 39.0).suspicious)
    }

    @Test
    fun textThatIsNoLabel() {
        assertTrue(parse("High Protein Pudding\nZutaten: Milch, Milcheiweiß 12 %").empty)
    }
}
