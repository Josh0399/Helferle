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

    // The next rows are what ML Kit returned for real photos.

    @Test
    fun unitColumnAndFootnoteWithASpace() {
        val values =
            parse(
                """
                Nährwerte 100 g Riegel 21 g je Riegel
                Energie (KJ/ kcal) 2360/566 496/119 6
                Fett (g) 35,0 7,4 11
                davon gesättigte (g) 22,6 4,7 24
                Kohlenhydrate (g) 53,5 11,2 4
                davon Zucker (g) 53,3 11,2 12
                Eiwelß (g) 8,7 1,8 4
                Salz (g) 0,313 0,066 OHN
                "Referenzmenge für einen durchschnittlichen Erwachsenen (8 400 KI/2 000 kcal) Farbstoffei
                """,
            )
        assertEquals(LabelValues(566.0, 8.7, 53.5, 35.0, FoodUnit.G), values)
    }

    @Test
    fun unitColumnReadAsNine() {
        assertEquals(35.0, parse("pro 100 g\nFett (9) 35,0 7,4").fat)
    }

    @Test
    fun aNumberFromTheSaltRowIsNotProtein() {
        assertNull(parse("o/100 g | o/Portion 30 g %RI\nEiweiß <001").protein)
    }

    @Test
    fun aNumberFromThePercentColumnIsNotCarbs() {
        assertNull(parse("pro 100 g\nKohlenhydrate 12").carbs)
    }

    @Test
    fun anotherAmountBeforeThePer100Column() {
        val values =
            parse(
                """
                Nährwerte pro 30 g pro 100 g
                Energie 108 kcal 360 kcal
                Fett 3 g 10 g
                Kohlenhydrate 15 g 50 g
                Eiweiß 3,6 g 12 g
                """,
            )
        assertEquals(LabelValues(360.0, 12.0, 50.0, 10.0, FoodUnit.G), values)
    }

    @Test
    fun aHeadOverTwoRowsIsNotGuessed() {
        assertTrue(parse("pro Portion\npro 100 g\nEnergie 108 kcal 360 kcal\nFett 3 g 10 g").empty)
    }

    @Test
    fun onlyValuesForAnotherAmountAreNotUsed() {
        assertTrue(parse("Nährwerte pro 30 g\nEnergie 108 kcal\nFett 3 g").empty)
    }

    @Test
    fun ingredientsMentioning100GramsAreNotTheHeader() {
        val values =
            parse(
                """
                Aus 140 g Tomaten je 100 g Ketchup
                Zutaten: Tomaten, Essig
                Salz, Zucker
                pro 15 g pro 100 g
                Energie 15 kcal 100 kcal
                """,
            )
        assertEquals(100.0, values.kcal)
    }

    @Test
    fun aLostUnitDoesNotShiftTheColumns() {
        val values = parse("pro 100 g pro Portion\nEnergie 360 108 kcal\nFett 10,5 3,2 g")
        assertNull(values.fat)
        assertNull(values.kcal)
    }

    @Test
    fun kjWithASpaceAsThousandsSeparator() {
        assertEquals(364.0, parse("pro 100 g\nEnergie 1 523 kJ").kcal)
    }

    @Test
    fun aDoubtfulValueStaysDoubtfulAfterMerging() {
        val phone = LabelValues(fat = 3.0, repaired = true)
        assertTrue(LabelValues().filledFrom(phone).suspicious)
        assertTrue(!LabelValues(fat = 3.0).filledFrom(phone).suspicious)
    }

    @Test
    fun textThatIsNoLabel() {
        assertTrue(parse("High Protein Pudding\nZutaten: Milch, Milcheiweiß 12 %").empty)
    }
}
