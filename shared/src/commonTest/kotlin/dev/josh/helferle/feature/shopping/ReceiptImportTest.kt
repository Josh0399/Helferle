package dev.josh.helferle.feature.shopping

import dev.josh.helferle.core.navigation.Route
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShopChain
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.ParsedReceipt
import dev.josh.helferle.feature.shopping.receipt.ReceiptLine
import dev.josh.helferle.feature.shopping.receipt.ReviewLine
import dev.josh.helferle.feature.shopping.receipt.TextFragment
import dev.josh.helferle.feature.shopping.receipt.TidyProposal
import dev.josh.helferle.feature.shopping.receipt.buildReview
import dev.josh.helferle.feature.shopping.receipt.joinRows
import dev.josh.helferle.feature.shopping.receipt.parseLidlReceipt
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReceiptImportTest {
    private val today = LocalDate(2026, 12, 15)

    private fun shop(
        id: String,
        postalCode: String?,
    ) = Shop(id, "Lidl", ShopChain.OTHER, postalCode, 1, 1, null)

    private fun line(
        name: String,
        cents: Int,
        discount: Int = 0,
    ) = ReceiptLine(name, 1.0, PriceUnit.PIECE, cents, cents, discount)

    @Test
    fun fragmentsAtTheSameHeightBecomeOneRow() {
        // A two-column layout: names on the left, prices on the right, slightly different heights.
        val rows =
            joinRows(
                listOf(
                    TextFragment("1,27 A", left = 700, top = 103, bottom = 129),
                    TextFragment("Bananen Fairtrade", left = 20, top = 100, bottom = 128),
                    TextFragment("Himbeeren", left = 20, top = 150, bottom = 178),
                    TextFragment("1,99 A", left = 700, top = 152, bottom = 180),
                    TextFragment("   ", left = 0, top = 160, bottom = 170),
                ),
            )

        assertEquals(listOf("Bananen Fairtrade 1,27 A", "Himbeeren 1,99 A"), rows)
    }

    @Test
    fun separateRowsStaySeparateEvenWhenTheyAreClose() {
        val rows =
            joinRows(
                listOf(
                    TextFragment("Paprika rot 1,99 A", left = 20, top = 100, bottom = 128),
                    TextFragment("Lidl Plus Rabatt -1,99", left = 40, top = 134, bottom = 162),
                ),
            )

        assertEquals(2, rows.size)
    }

    @Test
    fun joinedRowsAreParsedLikeAPrintedReceipt() {
        val fragments =
            listOf(
                TextFragment("Milch", 20, 100, 128),
                TextFragment("1,35 A", 700, 101, 129),
                TextFragment("zu zahlen", 20, 200, 228),
                TextFragment("1,35", 700, 200, 228),
            )

        val receipt = parseLidlReceipt(joinRows(fragments))

        assertEquals(135, receipt.lines.single().unitCents)
        assertTrue(receipt.balanced)
    }

    @Test
    fun aMatchingPostalCodeSelectsTheShop() {
        val parsed = ParsedReceipt(LocalDate(2026, 10, 12), "70771", 135, listOf(line("Milch", 135)))

        assertEquals("a", buildReview(parsed, listOf(shop("a", "70771"), shop("b", "70193")), today).shopId)
        assertNull(buildReview(parsed, listOf(shop("a", "70193")), today).shopId)
        // Two shops with the same postal code: the user decides.
        assertNull(buildReview(parsed, listOf(shop("a", "70771"), shop("b", "70771")), today).shopId)
    }

    @Test
    fun theBranchIsReadFromTheHeaderAndTheFooterAndTheMostSeenPostalCodeWins() {
        val receipt =
            parseLidlReceipt(
                listOf(
                    "Schwabstr. 91",
                    "70182 Stuttgart -West", // misread in the header
                    "Milch 1,35 A",
                    "zu zahlen 1,35",
                    "Einkauf getätigt in",
                    "Stuttgart-West",
                    "Schwabstr. 91",
                    "70193 Stuttgart-West",
                ),
            )

        // One vote each: the footer wins the tie.
        assertEquals("70193", receipt.postalCode)
        assertEquals("Stuttgart-West", receipt.city)
    }

    @Test
    fun aCutOffCityInTheFooterDoesNotShortenTheName() {
        val receipt =
            parseLidlReceipt(
                listOf(
                    "70197 Stuttgart-West",
                    "Milch 1,35 A",
                    "zu zahlen 1,35",
                    "Einkauf getätigt in",
                    "70197 Stuttgart",
                ),
            )

        assertEquals("70197", receipt.postalCode)
        assertEquals("Stuttgart-West", receipt.city)
    }

    @Test
    fun aWordSplitByTheRecogniserIsNotPreferredOverTheWholeWord() {
        val receipt =
            parseLidlReceipt(
                listOf(
                    "70771 Leinfelden-Echterdingen",
                    "Milch 1,35 A",
                    "zu zahlen 1,35",
                    "Einkauf getätigt in",
                    "70771 Lein felden-Echterdingen",
                ),
            )

        assertEquals("Leinfelden-Echterdingen", receipt.city)
    }

    @Test
    fun aBranchWithoutAShopIsOfferedAsANewLidlShopButNotChosen() {
        val parsed = ParsedReceipt(today, "70771", 135, listOf(line("Milch", 135)), city = "Leinfelden-Echterdingen")

        val review = buildReview(parsed, listOf(shop("a", "70193")), today)

        assertNull(review.shopId)
        assertFalse(review.createProposed)
        assertEquals("Lidl Leinfelden-Echterdingen", review.proposedShop?.name)
        assertEquals(ShopChain.LIDL, review.proposedShop?.chain)
        assertEquals("70771", review.proposedShop?.postalCode)
    }

    @Test
    fun anExistingShopIsNotProposedAgain() {
        val parsed = ParsedReceipt(today, "70771", 135, listOf(line("Milch", 135)), city = "Leinfelden-Echterdingen")

        val review = buildReview(parsed, listOf(shop("a", "70771")), today)

        assertEquals("a", review.shopId)
        assertNull(review.proposedShop)
        assertFalse(review.createProposed)
    }

    @Test
    fun theReviewSaysHowFarTheLinesAreFromTheTotal() {
        val parsed = ParsedReceipt(LocalDate(2026, 10, 12), null, 500, listOf(line("Milch", 135), line("Eier", 299)))

        val review = buildReview(parsed, emptyList(), today)

        assertFalse(review.balanced)
        assertEquals(66, review.difference)
    }

    @Test
    fun aMissingDateAndTotalAreFlaggedAndFilledIn() {
        val parsed = ParsedReceipt(null, null, null, listOf(line("Milch", 135)), depositCents = 25)

        val review = buildReview(parsed, emptyList(), today)

        assertEquals(today, review.boughtOn)
        assertFalse(review.dateFound)
        assertFalse(review.totalFound)
        assertEquals(160, review.totalCents)
        assertFalse(review.balanced)
    }

    @Test
    fun onlyIncludedNamedLinesWithAPriceAreSaved() {
        val parsed = ParsedReceipt(today, null, 435, listOf(line("Milch", 135), line("Eier", 299), line("Salz", 1)))
        val review = buildReview(parsed, emptyList(), today)

        val edited =
            review.copy(
                lines =
                    review.lines.mapIndexed { i, l ->
                        when (i) {
                            0 -> l.copy(bucket = LineBucket.DROP)
                            1 -> l.copy(name = "  Eier Freiland ")
                            else -> l.copy(unitCents = 0)
                        }
                    },
            )

        assertEquals(listOf("Eier Freiland"), edited.priceRows().map { it.productName })
    }

    @Test
    fun aTidiedLineIsSavedWithItsCleanNameGroupAndPackSize() {
        val parsed = ParsedReceipt(today, null, 229, listOf(line("Skyr Nat 450g", 229)))
        val review = buildReview(parsed, emptyList(), today)

        val tidied =
            review.lines.single().proposed(
                TidyProposal(0, LineBucket.TIDY, " Skyr natur ", " Skyr ", PackSize(450.0, PackUnit.G)),
            )

        val row = review.copy(lines = listOf(tidied)).priceRows().single()
        assertEquals("Skyr natur", row.productName)
        assertEquals("Skyr", row.group)
        assertEquals(PackSize(450.0, PackUnit.G), row.packSize)
        assertEquals("Skyr Nat 450g", tidied.name)
    }

    @Test
    fun aProposalNeverOverwritesALineTheUserAlreadyMoved() {
        val moved = ReviewLine("Milch", PriceUnit.PIECE, 135, 135).movedTo(LineBucket.DROP)

        assertEquals(moved, moved.proposed(TidyProposal(0, LineBucket.TIDY, "Vollmilch", "Milch")))
    }

    @Test
    fun aTidyProposalWithoutANameLeavesTheLineAsPrinted() {
        val line = ReviewLine("Milch", PriceUnit.PIECE, 135, 135)

        assertEquals(line, line.proposed(TidyProposal(0, LineBucket.TIDY, " ", "Milch")))
    }

    @Test
    fun movingALineBackToPrintedSavesThePrintedNameWithoutAGroup() {
        val tidied =
            ReviewLine("Skyr Nat", PriceUnit.PIECE, 229, 229)
                .proposed(TidyProposal(0, LineBucket.TIDY, "Skyr natur", "Skyr"))
        val review = buildReview(ParsedReceipt(today, null, 229, listOf(line("x", 229))), emptyList(), today)

        val row = review.copy(lines = listOf(tidied.movedTo(LineBucket.KEEP))).priceRows().single()

        assertEquals("Skyr Nat", row.productName)
        assertEquals("", row.group)
        assertNull(row.packSize)
    }

    @Test
    fun theReceiptScreenHasARoute() {
        assertEquals(Route.ReceiptImport, Route.decode(Route.ReceiptImport.encode()))
        assertEquals(Route.Products, Route.decode(Route.Products.encode()))
    }
}
