package dev.josh.helferle.feature.shopping.price

import dev.josh.helferle.feature.shopping.domain.ShoppingItem

/** A product that could be the price source of an item, with everything known about its prices (newest first). */
data class ProductChoice(
    val product: Product,
    val prices: List<Price>,
) {
    val latest: Price? get() = prices.firstOrNull()
}

/**
 * The history the user can pick from for [item]: the products of its group, plus a product that was chosen
 * before even if it no longer fits the name. Products with the most prices come first.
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
        .map { product ->
            val prices =
                byProduct[product.id]
                    .orEmpty()
                    .sortedWith(compareByDescending<Price> { it.boughtOn }.thenByDescending { it.createdAt })
            ProductChoice(product, prices)
        }.sortedWith(compareByDescending<ProductChoice> { it.prices.size }.thenBy { it.product.name.lowercase() })
}
