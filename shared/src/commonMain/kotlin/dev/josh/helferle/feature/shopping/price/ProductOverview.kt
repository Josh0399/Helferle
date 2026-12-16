package dev.josh.helferle.feature.shopping.price

/** A product with the prices to show for it (newest first). */
data class ProductRow(
    val product: Product,
    val prices: List<Price>,
) {
    val latest: Price? get() = prices.firstOrNull()
}

/** All products of one group, by name. */
data class ProductGroup(
    val name: String,
    val products: List<ProductRow>,
)

/**
 * The price book as groups of products, for the Products screen. With a [shopId] only products that were bought
 * there are listed, with only their prices from there. Groups differing in case are one group (the first spelling
 * wins); groups and products are sorted by name.
 */
fun productGroups(
    book: PriceBook,
    shopId: String? = null,
): List<ProductGroup> {
    val byProduct = book.prices.filter { it.deletedAt == null }.groupBy { it.productId }
    val rows =
        book.products
            .filter { it.deletedAt == null }
            .mapNotNull { product ->
                val prices =
                    byProduct[product.id]
                        .orEmpty()
                        .filter { shopId == null || it.shopId == shopId }
                        .sortedWith(compareByDescending<Price> { it.boughtOn }.thenByDescending { it.createdAt })
                if (shopId != null && prices.isEmpty()) null else ProductRow(product, prices)
            }
    val groups =
        rows
            .groupBy {
                it.product.group
                    .trim()
                    .lowercase()
            }.values
    // A product that is alone in a group named like itself is "not grouped": one section, not one header each.
    val (alone, shared) =
        groups.partition {
            it.size == 1 &&
                it
                    .single()
                    .product.group
                    .trim()
                    .equals(
                        it
                            .single()
                            .product.name
                            .trim(),
                        true,
                    )
        }
    val named =
        shared
            .map { inGroup ->
                ProductGroup(
                    name = inGroup.first().product.group,
                    products = inGroup.sortedBy { it.product.name.lowercase() },
                )
            }.sortedBy { it.name.lowercase() }
    val ungrouped = alone.flatten().sortedBy { it.product.name.lowercase() }
    return if (ungrouped.isEmpty()) named else named + ProductGroup(NOT_GROUPED, ungrouped)
}

/** The section for products that have no group of their own. */
const val NOT_GROUPED = "Not grouped"
