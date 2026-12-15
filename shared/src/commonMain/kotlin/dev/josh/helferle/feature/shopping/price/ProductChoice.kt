package dev.josh.helferle.feature.shopping.price

import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.cleanName

/**
 * A product that could be the price source of an item, with everything known about its prices (newest first).
 * Products with the same name are one choice: [prices] holds the prices of all of them, [product] is the one
 * with the most prices (the one that gets pinned when the user picks this choice).
 */
data class ProductChoice(
    val product: Product,
    val prices: List<Price>,
) {
    val latest: Price? get() = prices.firstOrNull()
}

/** Two products are the same if their names only differ in case or spacing. */
internal fun nameKey(name: String): String = cleanName(name).lowercase()

/**
 * The history the user can pick from for [item]: the products of its group, plus a product that was chosen
 * before even if it no longer fits the name. A name is listed once, with all its prices together, so buying
 * the same thing again counts up instead of adding a row. Names with the most prices come first.
 */
fun productChoices(
    item: ShoppingItem,
    book: PriceBook,
): List<ProductChoice> {
    val products = book.products.filter { it.deletedAt == null }
    val byProduct = book.prices.filter { it.deletedAt == null }.groupBy { it.productId }
    val chosen = item.productId?.let { id -> products.firstOrNull { it.id == id } }
    val shown = (listOfNotNull(chosen) + matchingProducts(item.name, products)).distinctBy { it.id }
    return shown
        .groupBy { nameKey(it.name) }
        .values
        .map { sameName ->
            val prices =
                sameName
                    .flatMap { byProduct[it.id].orEmpty() }
                    .sortedWith(compareByDescending<Price> { it.boughtOn }.thenByDescending { it.createdAt })
            // The product to pin: the chosen one if it is among them, else the one with the most prices.
            val pinned =
                sameName.firstOrNull { it.id == chosen?.id }
                    ?: sameName.maxBy { byProduct[it.id].orEmpty().size }
            ProductChoice(pinned, prices)
        }.sortedWith(compareByDescending<ProductChoice> { it.prices.size }.thenBy { it.product.name.lowercase() })
}
