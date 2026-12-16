package dev.josh.helferle.feature.shopping

import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.parseLidlReceipt
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Receipt rows as the OCR step returns them. The products and prices come from a real Lidl Plus receipt;
 * the address, card data and transaction numbers are left out or made up.
 */
class LidlReceiptParserTest {
    private val couponReceipt =
        """
        Teststr. 1
        12345 Teststadt
        EUR
        Kartoffeln Süß                       3,03 B
          1,522 kg x 1,99   EUR/kg
        Paprika rot, spitz                   1,99 A
          Lidl Plus Rabatt                  -1,99
        Broccoli               1,79 x   2    3,58 A
          Lidl Plus Rabatt                  -1,79
        K.champignons          1,99 x   2    3,98 A
          Lidl Plus Rabatt                  -0,40
        Multicol. Salat                      1,19 A
          Lidl Plus Rabatt                  -0,12
        Bio Cocktailstr.Toma                 2,99 A
        Petersilie kraus                     0,89 A
        Gemüsezwiebeln                       1,49 A
        Lakt.fr.Naturjoghurt   0,89 x   2    1,78 A
          Lidl Plus Rabatt                  -0,18
        Biol. Fri.Milch 3,8%                 1,35 A
        Gouda gerieben                       1,79 A
        Eier 10er Freilandh.                 2,99 A
          Lidl Plus Rabatt                  -2,99
        Bio Mandeldrink                      1,35 B
          Lidl Plus Rabatt                  -1,35
        Hähnchenwürzsalz 100                 0,85 A
        Bio Hafer Sahne                      0,85 A
        Stumpenkerze Vanille                 1,45 B
        LenorWäschepar.April                 6,45 B
        Bio Rinderhackfleisc                11,99 A
              Preisvorteil                  -0,50
        ----------------------------------------
        zu zahlen                           40,67
        Kreditkarte                         40,67
        Gesamter Preisvorteil
        9,32 EUR gespart
        12.10.26 15:28
        """.trimIndent().lines()

    @Test
    fun readsDateShopPostalCodeAndTotal() {
        val receipt = parseLidlReceipt(couponReceipt)

        assertEquals(LocalDate(2026, 10, 12), receipt.boughtOn)
        assertEquals("12345", receipt.postalCode)
        assertEquals(4067, receipt.totalCents)
        assertEquals(18, receipt.lines.size)
    }

    @Test
    fun theLinesAddUpToTheTotal() {
        val receipt = parseLidlReceipt(couponReceipt)

        assertTrue(receipt.balanced)
        assertEquals(4067, receipt.itemsCents)
    }

    @Test
    fun weighedGoodsGetAKgPrice() {
        val potatoes = parseLidlReceipt(couponReceipt).lines.first()

        assertEquals("Kartoffeln Süß", potatoes.name)
        assertEquals(PriceUnit.KG, potatoes.unit)
        assertEquals(1.522, potatoes.quantity)
        assertEquals(199, potatoes.unitCents)
        assertEquals(303, potatoes.netCents)
    }

    @Test
    fun multiBuysKeepTheUnitPriceAndDiscountsLowerTheLine() {
        val broccoli = parseLidlReceipt(couponReceipt).lines.single { it.name == "Broccoli" }

        assertEquals(2.0, broccoli.quantity)
        assertEquals(179, broccoli.unitCents)
        assertEquals(358, broccoli.grossCents)
        assertEquals(179, broccoli.discountCents)
        assertEquals(179, broccoli.netCents)
    }

    @Test
    fun aDiscountAfterTheLastItemAndPreisvorteilCount() {
        val lines = parseLidlReceipt(couponReceipt).lines

        assertEquals(50, lines.single { it.name == "Bio Rinderhackfleisc" }.discountCents)
        // The regular price is kept, so offers never lower the stored price.
        assertEquals(1199, lines.single { it.name == "Bio Rinderhackfleisc" }.unitCents)
    }

    @Test
    fun depositRowsAreNotProductsButCountForTheTotal() {
        val receipt =
            parseLidlReceipt(
                """
                Powerade Mount.Blast                 1,59 B
                Pfand 0,25 M                         0,25 B
                Mineralwasser still                  0,29 B
                Pfand 0,25 EM                        0,25 B
                Apfelringe                           1,49 A
                  Lidl Plus Rabatt                  -0,22
                Brezel m. Käse         0,99 x   2    1,98 A
                zu zahlen                           5,63
                24.10.2026 09:52
                """.trimIndent().lines(),
            )

        assertEquals(
            listOf(
                "Powerade Mount.Blast",
                "Mineralwasser still",
                "Apfelringe",
                "Brezel m. Käse",
            ),
            receipt.lines.map {
                it.name
            },
        )
        assertEquals(50, receipt.depositCents)
        assertTrue(receipt.balanced)
        assertEquals(LocalDate(2026, 10, 24), receipt.boughtOn)
    }

    @Test
    fun aDepositReturnIsNegativeAndItsDetailRowIsIgnored() {
        val receipt =
            parseLidlReceipt(
                """
                Hähnchen-Brustfilet                  5,19 A
                Pfandrückgabe                       -1,50 B
                  -6 x          0,25
                zu zahlen                           3,69
                """.trimIndent().lines(),
            )

        assertEquals(1, receipt.lines.size)
        assertEquals(-150, receipt.depositCents)
        assertTrue(receipt.balanced)
    }

    @Test
    fun aMissingRowIsNotBalancedSoTheReviewCanWarn() {
        val broken = couponReceipt.filterNot { it.startsWith("Petersilie") }

        val receipt = parseLidlReceipt(broken)

        assertFalse(receipt.balanced)
        assertEquals(17, receipt.lines.size)
    }

    @Test
    fun noiseAroundThePricesIsTolerated() {
        val receipt =
            parseLidlReceipt(
                listOf("  Milch\u00A0\u00A0 1,35 € A ", "", "EUR", "zu  zahlen  1,35"),
            )

        assertEquals(135, receipt.lines.single().unitCents)
        assertTrue(receipt.balanced)
    }

    // Damage the text recogniser really did on real receipts: "X" for "x", a doubled x, junk or a missing count
    // after the x, a space in "9, 90", a misspelt "Preisorteil" and an upper case x in the deposit detail row.
    @Test
    fun readsTheDamageTheRecogniserDoesToRealReceipts() {
        val receipt =
            parseLidlReceipt(
                listOf(
                    "Teststr. 1",
                    "12345 Teststadt",
                    "Brokkoli 1,59 X 2 3,18 A",
                    "Milch 1,35 x x 2 2,70 A",
                    "Zero 1,25 x NN 2 2,50 B",
                    "Skyr 1,49 X 2,98 A",
                    "Kastanien 3,29 A",
                    "0,332 kg x 9, 90 EUR/kg",
                    "Salz 0,85 A",
                    "Preisorteil -0,16",
                    "Pfandrückgabe -1,50 B",
                    "-6 X 0,25",
                    "zu zahlen 13,84",
                ),
            )

        assertEquals(listOf(2.0, 2.0, 2.0, 2.0, 0.332, 1.0), receipt.lines.map { it.quantity })
        assertEquals(listOf(159, 135, 125, 149), receipt.lines.take(4).map { it.unitCents })
        assertEquals(PriceUnit.KG, receipt.lines[4].unit)
        assertEquals(990, receipt.lines[4].unitCents)
        assertEquals(69, receipt.lines[5].netCents)
        assertEquals(-150, receipt.depositCents)
        assertTrue(receipt.balanced)
    }

    @Test
    fun theDateIsFoundEvenWhenTheRecogniserAddsSpaces() {
        val spaced = parseLidlReceipt(listOf("Milch 1,35 A", "zu zahlen 1,35", "5057 168079/81 24.11. 26 10: 56"))
        val spacedYear = parseLidlReceipt(listOf("Milch 1,35 A", "zu zahlen 1,35", "24.11. 2026 10:59 T-ID 60153416"))

        assertEquals(LocalDate(2026, 11, 24), spaced.boughtOn)
        assertEquals(LocalDate(2026, 11, 24), spacedYear.boughtOn)
    }

    @Test
    fun textWithoutATotalGivesNothingToTrust() {
        val receipt = parseLidlReceipt(listOf("hello", "world"))

        assertNull(receipt.totalCents)
        assertNull(receipt.boughtOn)
        assertEquals(emptyList(), receipt.lines)
        assertFalse(receipt.balanced)
    }
}
