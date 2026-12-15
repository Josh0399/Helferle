package dev.josh.helferle.feature.shopping.price

import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit

private const val MIN_WORD_LENGTH = 3
private const val RECENT_PRICES = 3
private const val MIN_COMPOUND_PART = 4
private const val MIN_TYPO_WORD = 5
private const val MIN_STEM = 4
private const val GRAMS_PER_KG = 1000.0

/** How an estimate was found, in the order the estimator tries them. */
enum class EstimateSource { TYPED, CHOSEN, USUAL }

/**
 * An approximate price for one shopping item. [unitCents] is the price for one [priceUnit] (a piece or pack,
 * a kg or a litre), [lineCents] for the whole line. [productName] is the product it is based on (null for a
 * typed price). [otherShop] is true when nothing is known for the list's shop and the price comes from
 * another shop.
 */
data class PriceEstimate(
    val unitCents: Int,
    val priceUnit: PriceUnit,
    val lineCents: Int,
    val source: EstimateSource,
    val productName: String?,
    val otherShop: Boolean,
)

/** The sum of the known estimates and how many items have none. Unknown items are never guessed. */
data class ListTotal(
    val cents: Int,
    val known: Int,
    val unknown: Int,
)

/**
 * Estimates the price of [item] for a list that belongs to [shopId] (null: no shop, every price counts).
 *
 * Order: a price typed for the item, then the product chosen from the history, then the usual product of the
 * item's group (bought most often at this shop, price = median of its last 3). Prices of the shop come first,
 * other shops are a fallback. Nothing known gives null.
 *
 * Units are converted in the background: an item in g counts as kg and an item in ml as litres, so 500 g at
 * 8,00 € per kg is 4,00 €. A product with a pack size converts between a piece price and a kg or L price in
 * both directions. Without one, a price per piece is used once for an item in kg or L (one pack is assumed) and
 * a price per kg or L cannot price an item counted in pieces, so it is skipped.
 */
fun estimatePrice(
    item: ShoppingItem,
    shopId: String?,
    book: PriceBook,
): PriceEstimate? = estimatePrice(item, shopId, PriceIndex(book))

/**
 * The same, for many items: build the [PriceIndex] once per price book and reuse it for every item. Cutting the
 * product names into word stems is the expensive part, and it does not depend on the item.
 */
fun estimatePrice(
    item: ShoppingItem,
    shopId: String?,
    index: PriceIndex,
): PriceEstimate? {
    val (basis, amount) = basisOf(item)
    item.customPriceCents?.let {
        return estimate(it, basis, basis, amount, EstimateSource.TYPED, null, otherShop = false)
    }

    val chosen = item.productId?.let { id -> index.byId[id] }
    val candidates =
        if (chosen != null) {
            // A name is one product: its twins (same name, other group) count with it.
            index.sameName(chosen)
        } else {
            index.matching(item.name)
        }
    if (candidates.isEmpty()) return null

    // Products with one name are one product: their prices go into one pool, with the pack size of any of them.
    val pools =
        candidates.groupBy { nameKey(it.name) }.values.map { twins ->
            val pack = twins.firstNotNullOfOrNull { it.packSize }
            // Only prices that can price this item: its own unit, a price per piece, or (for a piece item)
            // a price per kg or L when the pack size says what a piece weighs.
            val usable =
                twins.flatMap { index.pricesByProduct[it.id].orEmpty() }.filter {
                    it.unit == basis || it.unit == PriceUnit.PIECE || (pack != null && it.unit == pack.unit.basis)
                }
            Pool(twins.first(), usable, pack)
        }
    val source = if (chosen != null) EstimateSource.CHOSEN else EstimateSource.USUAL
    val atShop = pools.mapNotNull { usualPick(it, shopId, onlyShop = true) }
    pickBest(atShop)?.let { return estimateFrom(it, basis, amount, source, otherShop = false) }
    val anywhere = pools.mapNotNull { usualPick(it, shopId, onlyShop = false) }
    return pickBest(anywhere)?.let { estimateFrom(it, basis, amount, source, otherShop = shopId != null) }
}

/** The prices of one product (all products of a name together) that can price an item, and its pack size. */
private class Pool(
    val product: Product,
    val prices: List<Price>,
    val pack: PackSize?,
)

/**
 * A pick as an estimate for an item counted in [basis]. The pack size converts a piece price to a kg or L price
 * (2,29 € for 450 g is 5,09 € per kg) and a kg or L price to a piece price. Without a pack size a piece price is
 * used once, as before. The line is worked out from the exact value, so rounding the unit price cannot add up.
 */
private fun estimateFrom(
    pick: Pick,
    basis: PriceUnit,
    amount: Double,
    source: EstimateSource,
    otherShop: Boolean,
): PriceEstimate {
    val pack = pick.pack
    val (unit, exact) =
        when {
            pick.unit == basis || pack == null -> pick.unit to pick.cents.toDouble()
            pick.unit == PriceUnit.PIECE && basis == pack.unit.basis -> basis to pick.cents / pack.inBasisUnits
            basis == PriceUnit.PIECE && pick.unit == pack.unit.basis -> basis to pick.cents * pack.inBasisUnits
            else -> pick.unit to pick.cents.toDouble()
        }
    // A price per piece on a kg or L item (no pack size) is used once; any converted price scales with the amount.
    val line = if (unit == basis) kotlin.math.round(exact * amount).toInt() else pick.cents
    return PriceEstimate(kotlin.math.round(exact).toInt(), unit, line, source, pick.product.name, otherShop)
}

/** A product with its group and name already cut into word stems (see [matchingProducts]). */
internal class IndexedProduct(
    val product: Product,
) {
    val groupStems: List<String> = stems(product.group)
    val nameStems: List<String> = stems(product.name)
}

/**
 * A price book prepared for many estimates: the active products with their word stems, and the active prices
 * grouped by product. Build it once per price book (it only changes when a price or product changes).
 */
class PriceIndex(
    book: PriceBook,
) {
    internal val indexed: List<IndexedProduct> = book.products.filter { it.deletedAt == null }.map(::IndexedProduct)
    internal val byId: Map<String, Product> = indexed.associate { it.product.id to it.product }
    internal val pricesByProduct: Map<String, List<Price>> =
        book.prices.filter { it.deletedAt == null }.groupBy { it.productId }

    private val byName: Map<String, List<Product>> = indexed.map { it.product }.groupBy { nameKey(it.name) }

    internal fun sameName(product: Product): List<Product> = byName[nameKey(product.name)] ?: listOf(product)

    // The products an item name matches. A name gives the same answer until the book changes, so a tap on + or -
    // (which only changes an amount) finds it here. Not thread safe: use one index from one coroutine at a time.
    private val matches = HashMap<String, List<Product>>()

    internal fun matching(itemName: String): List<Product> =
        matches.getOrPut(itemName.trim().lowercase()) { matchingIndexed(itemName, indexed) }
}

/** Sums the line prices. Items without an estimate are counted, not guessed. */
fun listTotal(estimates: Collection<PriceEstimate?>): ListTotal =
    ListTotal(
        cents = estimates.sumOf { it?.lineCents ?: 0 },
        known = estimates.count { it != null },
        unknown = estimates.count { it == null },
    )

/** The unit an item counts in (pieces, kg or litres) and how many of that unit it is. */
internal fun basisOf(item: ShoppingItem): Pair<PriceUnit, Double> =
    when (item.unit) {
        ShoppingUnit.PCS, ShoppingUnit.PACK -> PriceUnit.PIECE to item.quantity
        ShoppingUnit.G -> PriceUnit.KG to item.quantity / GRAMS_PER_KG
        ShoppingUnit.KG -> PriceUnit.KG to item.quantity
        ShoppingUnit.ML -> PriceUnit.L to item.quantity / GRAMS_PER_KG
        ShoppingUnit.L -> PriceUnit.L to item.quantity
    }

private fun estimate(
    cents: Int,
    priceUnit: PriceUnit,
    basis: PriceUnit,
    amount: Double,
    source: EstimateSource,
    productName: String?,
    otherShop: Boolean,
): PriceEstimate {
    // A price in the item's own unit scales with the amount. A price per piece on a kg or L item is used once.
    val line = if (priceUnit == basis) kotlin.math.round(cents * amount).toInt() else cents
    return PriceEstimate(cents, priceUnit, line, source, productName, otherShop)
}

/** A product with the price to show for it and how often it was bought in the pool that was searched. */
private class Pick(
    val product: Product,
    val cents: Int,
    val unit: PriceUnit,
    val count: Int,
    val lastBought: kotlinx.datetime.LocalDate,
    val pack: PackSize?,
)

private fun usualPick(
    from: Pool,
    shopId: String?,
    onlyShop: Boolean,
): Pick? {
    val pool = if (onlyShop && shopId != null) from.prices.filter { it.shopId == shopId } else from.prices
    if (pool.isEmpty()) return null
    val newestFirst = pool.sortedWith(compareByDescending<Price> { it.boughtOn }.thenByDescending { it.createdAt })
    // The newest price decides the unit; the median only mixes prices of that unit.
    val unit = newestFirst.first().unit
    val recent = newestFirst.filter { it.unit == unit }.take(RECENT_PRICES)
    return Pick(
        from.product,
        median(recent.map { it.amountCents }),
        unit,
        pool.size,
        recent.first().boughtOn,
        from.pack,
    )
}

/** Most bought wins, then the most recently bought, then the name (so the result never flips at random). */
private fun pickBest(picks: List<Pick>): Pick? =
    picks
        .sortedWith(
            compareByDescending<Pick> { it.count }
                .thenByDescending { it.lastBought }
                .thenBy { it.product.name.lowercase() },
        ).firstOrNull()

/** The middle value. For two values the average, rounded. */
private fun median(values: List<Int>): Int {
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid] + 1) / 2
}

/**
 * Products that fit an item name, tried in this order, the first step with a hit wins:
 * 1. the group ("Milch" finds every product of the group "Milch"),
 * 2. the product names,
 * 3. the same two again, the other way round: the item is a compound that ends with a known word
 *    ("Vollmilch" ends with "Milch"). This comes after steps 1 and 2 so "Hafermilch" finds its own product first,
 * 4. the same two again with typos allowed ("Tomatoe" finds "Tomate").
 * Plural and other endings are ignored in every step ("Tomaten" = "Tomate" = "Tomato").
 */
internal fun matchingProducts(
    itemName: String,
    products: List<Product>,
): List<Product> = matchingIndexed(itemName, products.map(::IndexedProduct))

internal fun matchingIndexed(
    itemName: String,
    products: List<IndexedProduct>,
): List<Product> {
    val wanted = words(itemName).map(::stem)
    if (wanted.isEmpty()) return emptyList()
    val steps: List<(IndexedProduct) -> Boolean> =
        listOf(
            { fits(wanted, it.groupStems) },
            { fits(wanted, it.nameStems) },
            { endsWithKnown(wanted, it.groupStems) },
            { endsWithKnown(wanted, it.nameStems) },
            { closeTo(wanted, it.groupStems) },
            { closeTo(wanted, it.nameStems) },
        )
    return steps
        .firstNotNullOfOrNull { step -> products.filter(step).ifEmpty { null } }
        .orEmpty()
        .map { it.product }
}

private fun stems(text: String): List<String> = words(text).map(::stem)

/** Every wanted word must start or end a word of the text, so "Milch" fits "Vollmilch" (German compounds). */
private fun fits(
    wanted: List<String>,
    available: List<String>,
): Boolean = wanted.all { want -> available.any { it.startsWith(want) || it.endsWith(want) } }

/** Every wanted word must end with a word of the text (at least 4 letters, to keep false hits rare). */
private fun endsWithKnown(
    wanted: List<String>,
    available: List<String>,
): Boolean = wanted.all { want -> available.any { it.length >= MIN_COMPOUND_PART && want.endsWith(it) } }

/** Every wanted word must be one typo away from a word of the text (words of 5+ letters only). */
private fun closeTo(
    wanted: List<String>,
    available: List<String>,
): Boolean =
    wanted.all { want ->
        want.length >= MIN_TYPO_WORD && available.any { it.length >= MIN_TYPO_WORD && editDistance(want, it) <= 1 }
    }

private val ENDINGS = listOf("en", "er", "e", "n", "s", "o", "a")

/**
 * Cuts plural and case endings (at most two, and never below 4 letters), so "tomaten", "tomate" and "tomato"
 * all become "tomat". This is a rough rule for German and English food words, not a real stemmer.
 */
internal fun stem(word: String): String {
    var result = word
    repeat(2) {
        val ending = ENDINGS.firstOrNull { result.endsWith(it) && result.length - it.length >= MIN_STEM }
        if (ending != null) result = result.dropLast(ending.length)
    }
    return result
}

/** Number of single-letter changes (insert, delete, replace) between two words. */
internal fun editDistance(
    a: String,
    b: String,
): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
        }
        previous = current
    }
    return previous[b.length]
}

/**
 * Lower case, umlauts folded (ä -> ae), split at everything that is not a letter or digit, words under
 * 3 letters dropped. Short words can give false hits ("Reis" ends "Preis"), so the result is a hint.
 */
internal fun words(text: String): List<String> =
    text
        .lowercase()
        .replace("ä", "ae")
        .replace("ö", "oe")
        .replace("ü", "ue")
        .replace("ß", "ss")
        .split(Regex("[^a-z0-9]+"))
        .filter { it.length >= MIN_WORD_LENGTH }
