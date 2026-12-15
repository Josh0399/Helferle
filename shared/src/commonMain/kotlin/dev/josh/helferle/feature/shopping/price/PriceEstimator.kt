package dev.josh.helferle.feature.shopping.price

import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit

private const val MIN_WORD_LENGTH = 3
private const val RECENT_PRICES = 3
private const val MIN_COMPOUND_PART = 4

/** How an estimate was found, in the order the estimator tries them. */
enum class EstimateSource { TYPED, CHOSEN, USUAL }

/**
 * An approximate price for one shopping item. [unitCents] is for one piece or pack, [lineCents] for the
 * whole line. [productName] is the product it is based on (null for a typed price). [otherShop] is true when
 * nothing is known for the list's shop and the price comes from another shop.
 */
data class PriceEstimate(
    val unitCents: Int,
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
 * Prices are per piece or pack: the line price is multiplied by the quantity for pieces and packs. For
 * weights and volumes the quantity says how much, not how many, so the price is used once.
 */
fun estimatePrice(
    item: ShoppingItem,
    shopId: String?,
    book: PriceBook,
): PriceEstimate? {
    item.customPriceCents?.let { return estimate(it, item, EstimateSource.TYPED, null, otherShop = false) }

    val products = book.products.filter { it.deletedAt == null }
    val byProduct = book.prices.filter { it.deletedAt == null }.groupBy { it.productId }

    val chosen = item.productId?.let { id -> products.firstOrNull { it.id == id } }
    val candidates =
        if (chosen != null) {
            listOf(chosen)
        } else {
            matchingProducts(item.name, products)
        }
    if (candidates.isEmpty()) return null

    val source = if (chosen != null) EstimateSource.CHOSEN else EstimateSource.USUAL
    val atShop = candidates.mapNotNull { usualPick(it, byProduct[it.id].orEmpty(), shopId, onlyShop = true) }
    pickBest(atShop)?.let {
        return estimate(it.cents, item, source, it.product.name, otherShop = false)
    }
    val anywhere = candidates.mapNotNull { usualPick(it, byProduct[it.id].orEmpty(), shopId, onlyShop = false) }
    return pickBest(anywhere)?.let {
        estimate(it.cents, item, source, it.product.name, otherShop = shopId != null)
    }
}

/** Sums the line prices. Items without an estimate are counted, not guessed. */
fun listTotal(estimates: Collection<PriceEstimate?>): ListTotal =
    ListTotal(
        cents = estimates.sumOf { it?.lineCents ?: 0 },
        known = estimates.count { it != null },
        unknown = estimates.count { it == null },
    )

private fun estimate(
    unitCents: Int,
    item: ShoppingItem,
    source: EstimateSource,
    productName: String?,
    otherShop: Boolean,
): PriceEstimate {
    val perPiece = item.unit == ShoppingUnit.PCS || item.unit == ShoppingUnit.PACK
    val line = if (perPiece) kotlin.math.round(unitCents * item.quantity).toInt() else unitCents
    return PriceEstimate(unitCents, line, source, productName, otherShop)
}

/** A product with the price to show for it and how often it was bought in the pool that was searched. */
private class Pick(
    val product: Product,
    val cents: Int,
    val count: Int,
    val lastBought: kotlinx.datetime.LocalDate,
)

private fun usualPick(
    product: Product,
    prices: List<Price>,
    shopId: String?,
    onlyShop: Boolean,
): Pick? {
    val pool = if (onlyShop && shopId != null) prices.filter { it.shopId == shopId } else prices
    if (pool.isEmpty()) return null
    val recent =
        pool
            .sortedWith(
                compareByDescending<Price> {
                    it.boughtOn
                }.thenByDescending { it.createdAt },
            ).take(RECENT_PRICES)
    return Pick(product, median(recent.map { it.amountCents }), pool.size, recent.first().boughtOn)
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
 *    ("Vollmilch" ends with "Milch"). This comes last so "Hafermilch" finds its own product first.
 */
internal fun matchingProducts(
    itemName: String,
    products: List<Product>,
): List<Product> {
    val wanted = words(itemName)
    if (wanted.isEmpty()) return emptyList()
    val steps: List<(Product) -> Boolean> =
        listOf(
            { fits(wanted, words(it.group)) },
            { fits(wanted, words(it.name)) },
            { endsWithKnown(wanted, words(it.group)) },
            { endsWithKnown(wanted, words(it.name)) },
        )
    return steps.firstNotNullOfOrNull { step -> products.filter(step).ifEmpty { null } }.orEmpty()
}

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
