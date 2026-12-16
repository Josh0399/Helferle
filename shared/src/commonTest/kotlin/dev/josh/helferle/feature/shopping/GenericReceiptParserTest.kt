package dev.josh.helferle.feature.shopping

import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.ParsedReceipt
import dev.josh.helferle.feature.shopping.receipt.buildReview
import dev.josh.helferle.feature.shopping.receipt.parseReceipt
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GenericReceiptParserTest {
    // Made up, in the layout of a REWE till receipt.
    private val rewe =
        listOf(
            "REWE",
            "Musterstr. 1",
            "70173 Stuttgart",
            "EUR",
            "GOUDA JUNG 2,49 B",
            "JOGHURT NATUR 2,38 B",
            "2 Stk x 1,19",
            "BANANEN 1,09 B",
            "0,845 kg x 1,29 EUR/kg",
            "PFAND 0,25 EURO 0,25 A *",
            "LEERGUT -0,75 A",
            "-----------",
            "SUMME EUR 5,46",
            "Geg. BAR EUR 10,00",
            "Rückgeld BAR EUR 4,54",
            "B= 7,0% 5,57 0,39 5,96",
            "Datum: 14.11.2026",
        )

    @Test
    fun aReweLikeReceiptIsReadAndAddsUp() {
        val receipt = parseReceipt(rewe)

        assertEquals(listOf("GOUDA JUNG", "JOGHURT NATUR", "BANANEN"), receipt.lines.map { it.name })
        assertEquals(546, receipt.totalCents)
        assertEquals(-50, receipt.depositCents)
        assertTrue(receipt.balanced)
        assertEquals(LocalDate(2026, 11, 14), receipt.boughtOn)
        assertEquals("70173", receipt.postalCode)
        assertEquals(ShopChain.REWE, receipt.chain)
    }

    @Test
    fun aQuantityRowUnderTheProductGivesTheUnitPrice() {
        val yoghurt = parseReceipt(rewe).lines[1]

        assertEquals(2.0, yoghurt.quantity)
        assertEquals(119, yoghurt.unitCents)
    }

    @Test
    fun aWeighedProductGetsItsKiloPrice() {
        val bananas = parseReceipt(rewe).lines[2]

        assertEquals(PriceUnit.KG, bananas.unit)
        assertEquals(129, bananas.unitCents)
    }

    @Test
    fun aQuantityRowAboveTheProductBelongsToTheNextOne() {
        val receipt = parseReceipt(listOf("Brot 2,20", "3 x 0,45", "Brötchen 1,35", "Summe 3,55"))

        assertEquals(listOf(1.0, 3.0), receipt.lines.map { it.quantity })
        assertEquals(listOf(220, 45), receipt.lines.map { it.unitCents })
    }

    @Test
    fun amountsWithADotAreRead() {
        val receipt = parseReceipt(listOf("Kaffee 6.99", "TOTAL 6.99", "03.12.26"))

        assertEquals(699, receipt.lines.single().unitCents)
        assertTrue(receipt.balanced)
        assertEquals(LocalDate(2026, 12, 3), receipt.boughtOn)
    }

    @Test
    fun aDiscountLowersTheProductAbove() {
        val receipt = parseReceipt(listOf("Butter 2,29", "Rabatt -0,50", "Summe 1,79"))

        assertEquals(50, receipt.lines.single().discountCents)
        assertTrue(receipt.balanced)
    }

    @Test
    fun withoutATotalReadingStopsAtThePayment() {
        val receipt = parseReceipt(listOf("Salz 0,39", "girocard 0,39", "Trinkgeld 1,00"))

        assertEquals(listOf("Salz"), receipt.lines.map { it.name })
        assertNull(receipt.totalCents)
    }

    @Test
    fun aMisreadSumIsStillTheTotal() {
        listOf("SUHE EUR 1,99", "SLME EUR 1,99", "Sumne EUR: 1,99").forEach { total ->
            assertEquals(199, parseReceipt(listOf("Tee 1,99 B", total)).totalCents, total)
        }
    }

    @Test
    fun aProductThatStartsLikeSumIsNotTheTotal() {
        val receipt = parseReceipt(listOf("Suppe 1,99 B", "Summe 1,99"))

        assertEquals(listOf("Suppe"), receipt.lines.map { it.name })
    }

    @Test
    fun aMultiBuyOnTheProductsOwnRowIsRead() {
        val receipt = parseReceipt(listOf("Sonnenmais 0,99 x 2 1,98 A", "Summe 1,98"))

        val line = receipt.lines.single()
        assertEquals("Sonnenmais", line.name)
        assertEquals(2.0, line.quantity)
        assertEquals(99, line.unitCents)
    }

    @Test
    fun aMisreadUnitPriceIsWorkedOutFromTheAmount() {
        val receipt = parseReceipt(listOf("Riegel D,50 x 4 2,00 B", "Summe 2,00"))

        assertEquals(50, receipt.lines.single().unitCents)
    }

    @Test
    fun taxCodesReadAsDigitsAndSpacesInAmountsAreAccepted() {
        val receipt = parseReceipt(listOf("Linsen 1,50 8", "Hummus 2. 79 B", "Karton 0,25C", "Summe 4,54"))

        assertEquals(listOf(150, 279, 25), receipt.lines.map { it.unitCents })
        assertTrue(receipt.balanced)
    }

    @Test
    fun aDiscountWithoutItsMinusSignIsStillADiscount() {
        val receipt = parseReceipt(listOf("Simkarte 9,95 A", "Karte 50 % Rabatt 4,97 A", "Summe 4,98"))

        assertEquals(1, receipt.lines.size)
        assertTrue(receipt.balanced)
    }

    @Test
    fun aDateWithAMisreadCommaIsFound() {
        val receipt = parseReceipt(listOf("Tee 1,99 B", "Summe 1,99", "07, 05. 2025"))

        assertEquals(LocalDate(2025, 5, 7), receipt.boughtOn)
    }

    @Test
    fun aLidlTotalWithZReadAs2GoesToTheLidlParser() {
        val receipt = parseReceipt(listOf("Milch 1,35 A", "2u zahlen 1,35"))

        assertEquals(ShopChain.LIDL, receipt.chain)
        assertTrue(receipt.balanced)
    }

    @Test
    fun aLidlTotalStillGoesToTheLidlParser() {
        val receipt = parseReceipt(listOf("Milch 1,35 A", "zu zahlen 1,35", "05.10.26 11:49"))

        assertEquals(ShopChain.LIDL, receipt.chain)
        assertTrue(receipt.balanced)
    }

    @Test
    fun anUnknownShopIsNotProposed() {
        val parsed = parseReceipt(listOf("Hofladen Beispiel", "70173 Stuttgart", "Eier 3,20", "Summe 3,20"))

        assertNull(parsed.chain)
        assertNull(buildReview(parsed, emptyList(), LocalDate(2026, 12, 16)).proposedShop)
    }

    @Test
    fun aReweBranchIsOfferedAsAReweShop() {
        val parsed = ParsedReceipt(null, "70173", 100, emptyList(), city = "Stuttgart", chain = ShopChain.REWE)

        val proposed = buildReview(parsed, emptyList(), LocalDate(2026, 12, 16)).proposedShop

        assertEquals("REWE Stuttgart", proposed?.name)
        assertEquals(ShopChain.REWE, proposed?.chain)
    }
}
