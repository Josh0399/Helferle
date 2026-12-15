package dev.josh.helferle.feature.shopping

import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.price.EstimateSource
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.Price
import dev.josh.helferle.feature.shopping.price.PriceBook
import dev.josh.helferle.feature.shopping.price.PriceIndex
import dev.josh.helferle.feature.shopping.price.PriceSource
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.price.Product
import dev.josh.helferle.feature.shopping.price.estimatePrice
import dev.josh.helferle.feature.shopping.price.formatCents
import dev.josh.helferle.feature.shopping.price.listTotal
import dev.josh.helferle.feature.shopping.price.parseCents
import dev.josh.helferle.feature.shopping.price.productChoices
import dev.josh.helferle.feature.shopping.price.productGroups
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PriceEstimatorTest {
    private val lidl = "shop-lidl"
    private val rewe = "shop-rewe"

    private fun item(
        name: String,
        quantity: Double = 1.0,
        unit: ShoppingUnit = ShoppingUnit.PCS,
        productId: String? = null,
        customPriceCents: Int? = null,
    ) = ShoppingItem("i", "l", name, quantity, unit, null, 1, 1, null, 0.0, productId, customPriceCents)

    private fun product(
        id: String,
        name: String,
        group: String,
        deleted: Boolean = false,
        pack: PackSize? = null,
    ) = Product(id, name, group, 1, 1, if (deleted) 5 else null, pack)

    private var priceCounter = 0

    private fun price(
        productId: String,
        cents: Int,
        day: Int,
        shopId: String? = lidl,
        unit: PriceUnit = PriceUnit.PIECE,
    ) = Price(
        "p${priceCounter++}",
        productId,
        shopId,
        cents,
        LocalDate(2026, 5, day),
        PriceSource.RECEIPT,
        1,
        1,
        null,
        unit,
    )

    private val milk = product("fresh", "Biol. Fri.Milch 3,8%", "Milch")
    private val milkLow = product("low", "Frische Milch 1,5%", "Milch")
    private val oat = product("oat", "Oatly Barista", "Pflanzendrink")

    @Test
    fun oneIndexForManyItemsGivesTheSameEstimatesAsOneBookPerItem() {
        val book =
            PriceBook(
                listOf(milk, milkLow, oat),
                listOf(price("fresh", 135, 1), price("fresh", 135, 2), price("low", 109, 3), price("oat", 255, 4)),
            )
        val index = PriceIndex(book)
        val items = listOf(item("Milch", 2.0), item("Vollmilch"), item("Oatly"), item("Schrauben"), item("milch "))

        // The second "Milch" comes from the index memo and must not differ from a fresh calculation.
        repeat(2) {
            items.forEach { assertEquals(estimatePrice(it, lidl, book), estimatePrice(it, lidl, index)) }
        }
    }

    @Test
    fun theSameNameIsOneSuggestionWithAllItsPricesAndAPinnedProductStillSeesAllOfThem() {
        // Two products with one name (made before names were unique), one under a group and one on its own.
        val twinA = product("a", "Frische Milch", "Milch")
        val twinB = product("b", "frische  Milch ", "Frische Milch")
        val book =
            PriceBook(
                listOf(twinA, twinB, oat),
                listOf(price("a", 119, 1), price("b", 129, 2), price("b", 125, 3), price("oat", 255, 4)),
            )

        val choices = productChoices(item("Milch"), book)

        assertEquals(1, choices.size)
        assertEquals(3, choices.single().prices.size)
        // The pinned product is the one with the most prices.
        assertEquals("b", choices.single().product.id)
        // Pinned to one twin, the item still uses the prices of both: newest of the last three is 125.
        assertEquals(125, estimatePrice(item("Milch", productId = "a"), lidl, book)?.unitCents)
    }

    @Test
    fun aPieceWithAPackSizeIsPricedPerKgForAnItemInGrams() {
        // 2,29 € for a 450 g pack of Skyr is 5,09 € per kg, so 500 g cost about 2,54 €.
        val skyr = product("skyr", "Skyr natur", "Skyr", pack = PackSize(450.0, PackUnit.G))
        val book = PriceBook(listOf(skyr), listOf(price("skyr", 229, 1)))

        val estimate = estimatePrice(item("Skyr", 500.0, ShoppingUnit.G), lidl, book)

        assertEquals(509, estimate?.unitCents)
        assertEquals(PriceUnit.KG, estimate?.priceUnit)
        assertEquals(254, estimate?.lineCents)
    }

    @Test
    fun aKgPriceWithAPackSizeIsPricedPerPieceForAnItemInPieces() {
        // 8,00 € per kg and a 250 g piece: 2,00 € a piece, 4,00 € for two.
        val zucchini = product("zu", "Zucchini", "Zucchini", pack = PackSize(250.0, PackUnit.G))
        val book = PriceBook(listOf(zucchini), listOf(price("zu", 800, 1, unit = PriceUnit.KG)))

        val estimate = estimatePrice(item("Zucchini", 2.0), lidl, book)

        assertEquals(200, estimate?.unitCents)
        assertEquals(PriceUnit.PIECE, estimate?.priceUnit)
        assertEquals(400, estimate?.lineCents)
    }

    @Test
    fun withoutAPackSizeAKgPriceStillCannotPriceAPieceItem() {
        val zucchini = product("zu", "Zucchini", "Zucchini")
        val book = PriceBook(listOf(zucchini), listOf(price("zu", 800, 1, unit = PriceUnit.KG)))

        assertNull(estimatePrice(item("Zucchini", 2.0), lidl, book))
    }

    @Test
    fun aMillilitrePackSizeDoesNotConvertToKg() {
        // A pack in ml says nothing about kg, so a kg price still cannot price the piece item.
        val milk = product("m", "Milch", "Milch", pack = PackSize(1000.0, PackUnit.ML))
        val book = PriceBook(listOf(milk), listOf(price("m", 150, 1, unit = PriceUnit.KG)))

        assertNull(estimatePrice(item("Milch"), lidl, book))
    }

    @Test
    fun aPackSizeNeedsASensibleAmount() {
        assertNull(PackSize.of(0.0, PackUnit.G))
        assertNull(PackSize.of(-5.0, PackUnit.G))
        assertNull(PackSize.of(Double.NaN, PackUnit.ML))
        assertNull(PackSize.of(450.0, null))
        assertEquals(PackSize(450.0, PackUnit.G), PackSize.of(450.0, PackUnit.G))
    }

    @Test
    fun productsAreListedByGroupAndCanBeLimitedToAShop() {
        val book =
            PriceBook(
                listOf(milk, milkLow, oat, product("gone", "Altes", "Milch", deleted = true)),
                listOf(price("fresh", 135, 1, lidl), price("low", 109, 2, rewe), price("oat", 255, 3, rewe)),
            )

        val all = productGroups(book)
        assertEquals(listOf("Milch", "Pflanzendrink"), all.map { it.name })
        assertEquals(listOf("Biol. Fri.Milch 3,8%", "Frische Milch 1,5%"), all.first().products.map { it.product.name })

        val atRewe = productGroups(book, rewe)
        assertEquals(listOf("Milch", "Pflanzendrink"), atRewe.map { it.name })
        assertEquals(listOf("Frische Milch 1,5%"), atRewe.first().products.map { it.product.name })
        assertTrue(productGroups(book, "shop-unknown").isEmpty())
    }

    @Test
    fun productsThatAreTheirOwnGroupAreCollectedAtTheEnd() {
        val skyr = product("skyr", "Skyr", "Skyr")
        val apple = product("apple", "Apfel", "apfel")
        val book = PriceBook(listOf(skyr, apple, milk, milkLow), emptyList())

        val groups = productGroups(book)

        assertEquals(listOf("Milch", "Not grouped"), groups.map { it.name })
        assertEquals(listOf("Apfel", "Skyr"), groups.last().products.map { it.product.name })
    }

    @Test
    fun noDataGivesNoPrice() {
        assertNull(estimatePrice(item("Milch"), lidl, PriceBook()))
    }

    @Test
    fun anItemWithoutAMatchingProductGivesNoPrice() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1)))
        assertNull(estimatePrice(item("Schrauben"), lidl, book))
    }

    @Test
    fun theUsualProductOfTheGroupWins() {
        // 3 purchases of the 3,8 % milk, 1 of the 1,5 % milk: the group "Milch" has a usual one.
        val book =
            PriceBook(
                listOf(milk, milkLow),
                listOf(price("fresh", 135, 1), price("fresh", 135, 8), price("fresh", 135, 15), price("low", 125, 10)),
            )

        val estimate = estimatePrice(item("Milch"), lidl, book)

        assertEquals(135, estimate?.lineCents)
        assertEquals("Biol. Fri.Milch 3,8%", estimate?.productName)
        assertEquals(EstimateSource.USUAL, estimate?.source)
        assertFalse(estimate!!.otherShop)
    }

    @Test
    fun theGroupIsTriedBeforeTheProductNames() {
        // "Milch" must not pick the oat drink just because a word of its name could fit.
        val oatMilk = product("hafer", "Hafermilch", "Pflanzendrink")
        val book = PriceBook(listOf(oatMilk, milk), listOf(price("hafer", 199, 1), price("fresh", 135, 2)))

        assertEquals("Biol. Fri.Milch 3,8%", estimatePrice(item("Milch"), lidl, book)?.productName)
    }

    @Test
    fun theMedianOfTheLastThreePricesIgnoresAnOutlierOffer() {
        val book =
            PriceBook(
                listOf(milk),
                listOf(price("fresh", 99, 20), price("fresh", 135, 10), price("fresh", 135, 5), price("fresh", 500, 1)),
            )

        // last three by date: 99 (day 20), 135, 135 -> median 135
        assertEquals(135, estimatePrice(item("Milch"), lidl, book)?.unitCents)
    }

    @Test
    fun twoPricesGiveTheirAverage() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 100, 1), price("fresh", 150, 2)))

        assertEquals(125, estimatePrice(item("Milch"), lidl, book)?.unitCents)
    }

    @Test
    fun pricesOfTheListsShopComeFirst() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1, lidl), price("fresh", 99, 2, rewe)))

        val estimate = estimatePrice(item("Milch"), lidl, book)

        assertEquals(135, estimate?.unitCents)
        assertFalse(estimate!!.otherShop)
    }

    @Test
    fun anotherShopIsAFallbackAndMarkedAsSuch() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 99, 2, rewe)))

        val estimate = estimatePrice(item("Milch"), lidl, book)

        assertEquals(99, estimate?.unitCents)
        assertTrue(estimate!!.otherShop)
    }

    @Test
    fun aListWithoutAShopUsesEveryPriceAndNeverSaysOtherShop() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 99, 2, rewe)))

        val estimate = estimatePrice(item("Milch"), null, book)

        assertEquals(99, estimate?.unitCents)
        assertFalse(estimate!!.otherShop)
    }

    @Test
    fun aChosenProductBeatsTheUsualOne() {
        val book =
            PriceBook(
                listOf(milk, milkLow),
                listOf(price("fresh", 135, 1), price("fresh", 135, 2), price("low", 125, 3)),
            )

        val estimate = estimatePrice(item("Milch", productId = "low"), lidl, book)

        assertEquals(125, estimate?.unitCents)
        assertEquals(EstimateSource.CHOSEN, estimate?.source)
    }

    @Test
    fun aDeletedChosenProductFallsBackToTheUsualOne() {
        val gone = product("low", "Frische Milch 1,5%", "Milch", deleted = true)
        val book = PriceBook(listOf(milk, gone), listOf(price("fresh", 135, 1), price("low", 125, 3)))

        val estimate = estimatePrice(item("Milch", productId = "low"), lidl, book)

        assertEquals(135, estimate?.unitCents)
        assertEquals(EstimateSource.USUAL, estimate?.source)
    }

    @Test
    fun aTypedPriceBeatsEverythingEvenWithoutData() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1)))

        val estimate = estimatePrice(item("Milch", productId = "fresh", customPriceCents = 80), lidl, book)

        assertEquals(80, estimate?.unitCents)
        assertEquals(EstimateSource.TYPED, estimate?.source)
        assertEquals(80, estimatePrice(item("Schrauben", customPriceCents = 80), lidl, PriceBook())?.lineCents)
    }

    @Test
    fun piecesAndPacksAreMultipliedByTheQuantity() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1)))

        assertEquals(270, estimatePrice(item("Milch", quantity = 2.0), lidl, book)?.lineCents)
        assertEquals(405, estimatePrice(item("Milch", quantity = 3.0, unit = ShoppingUnit.PACK), lidl, book)?.lineCents)
    }

    @Test
    fun weightsAndVolumesUseThePriceOnce() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1)))

        assertEquals(135, estimatePrice(item("Milch", quantity = 500.0, unit = ShoppingUnit.ML), lidl, book)?.lineCents)
    }

    @Test
    fun aGermanCompoundFindsItsGroup() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1)))

        assertEquals(135, estimatePrice(item("Vollmilch"), lidl, book)?.unitCents)
    }

    @Test
    fun deletedPricesAreIgnored() {
        val gone = price("fresh", 50, 9).copy(deletedAt = 7)
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1), gone))

        assertEquals(135, estimatePrice(item("Milch"), lidl, book)?.unitCents)
    }

    @Test
    fun theTotalCountsItemsWithoutAPrice() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1)))
        val estimates =
            listOf(item("Milch", quantity = 2.0), item("Schrauben")).map { estimatePrice(it, lidl, book) }

        val total = listTotal(estimates)

        assertEquals(270, total.cents)
        assertEquals(1, total.known)
        assertEquals(1, total.unknown)
    }

    @Test
    fun theHistoryListsTheGroupWithTheMostBoughtProductFirstAndKeepsAChosenOne() {
        val book =
            PriceBook(
                listOf(milk, milkLow, oat),
                listOf(price("fresh", 135, 1), price("fresh", 135, 2), price("low", 125, 3), price("oat", 255, 4)),
            )

        val plain = productChoices(item("Milch"), book)
        assertEquals(listOf("fresh", "low"), plain.map { it.product.id })
        assertEquals(listOf(2, 1), plain.map { it.prices.size })

        // A product chosen earlier stays in the list, even when it is in another group.
        val withChosen = productChoices(item("Milch", productId = "oat"), book).map { it.product.id }
        assertEquals(setOf("oat", "fresh", "low"), withChosen.toSet())
    }

    @Test
    fun aPricePerLitreScalesWithTheAmountAndConvertsMl() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1, unit = PriceUnit.L)))

        assertEquals(270, estimatePrice(item("Milch", 2.0, ShoppingUnit.L), lidl, book)?.lineCents)
        assertEquals(68, estimatePrice(item("Milch", 500.0, ShoppingUnit.ML), lidl, book)?.lineCents)
    }

    @Test
    fun aPricePerKgConvertsGrams() {
        val gouda = product("gouda", "Gouda am Stück", "Käse")
        val book = PriceBook(listOf(gouda), listOf(price("gouda", 1000, 1, unit = PriceUnit.KG)))

        assertEquals(500, estimatePrice(item("Käse", 500.0, ShoppingUnit.G), lidl, book)?.lineCents)
        assertEquals(1500, estimatePrice(item("Käse", 1.5, ShoppingUnit.KG), lidl, book)?.lineCents)
    }

    @Test
    fun aPricePerKgCannotPriceAnItemCountedInPieces() {
        val bananas = product("ban", "Bananen", "Banane")
        val book = PriceBook(listOf(bananas), listOf(price("ban", 129, 1, unit = PriceUnit.KG)))

        assertNull(estimatePrice(item("Banane", 3.0), lidl, book))
    }

    @Test
    fun aTypedPriceIsPerKgOrLitreForItemsInThoseUnits() {
        assertEquals(
            400,
            estimatePrice(item("Käse", 500.0, ShoppingUnit.G, customPriceCents = 800), lidl, PriceBook())?.lineCents,
        )
    }

    @Test
    fun similarWritingFindsTheSameProduct() {
        val tomato = product("tom", "Cherrystrauchtomaten", "Tomate")
        val book = PriceBook(listOf(tomato), listOf(price("tom", 299, 1)))

        listOf("Tomaten", "Tomate", "Tomato", "Tomatoe", "tomaten", "Strauchtomaten", "Tomatn").forEach {
            assertEquals(299, estimatePrice(item(it), lidl, book)?.unitCents, it)
        }
    }

    @Test
    fun aTypoInALongerWordStillFindsTheProduct() {
        val book = PriceBook(listOf(milk), listOf(price("fresh", 135, 1)))

        assertEquals(135, estimatePrice(item("Milsch"), lidl, book)?.unitCents)
        assertNull(estimatePrice(item("Mehl"), lidl, book))
    }

    @Test
    fun centsAreFormattedAndParsed() {
        assertEquals("1,15 €", formatCents(115))
        assertEquals("0,05 €", formatCents(5))
        assertEquals("12,00 €", formatCents(1200))
        assertEquals(115, parseCents("1,15"))
        assertEquals(115, parseCents(" 1.15 "))
        assertEquals(200, parseCents("2"))
        assertNull(parseCents("0"))
        assertNull(parseCents("-1"))
        assertNull(parseCents("abc"))
    }
}
