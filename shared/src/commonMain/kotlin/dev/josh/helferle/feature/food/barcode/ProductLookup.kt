package dev.josh.helferle.feature.food.barcode

import dev.josh.helferle.feature.food.label.LabelValues

/** What a barcode lookup found. The values are per 100 g or ml, and what the product lacks stays null. */
data class ScannedProduct(
    val barcode: String,
    val name: String?,
    val brand: String?,
    val values: LabelValues,
    /** The size of one serving in the unit of [values], if the product names one. */
    val servingAmount: Double?,
)

sealed interface Lookup {
    data class Found(
        val product: ScannedProduct,
    ) : Lookup

    /** The service answered, and does not know this barcode. */
    data object NotFound : Lookup

    /** No answer: no network, a busy service, or something unreadable. */
    data object Failed : Lookup
}

/** Finds a product by its barcode in an online database. Only the barcode number leaves the device (ADR 0036). */
interface ProductLookup {
    suspend fun find(barcode: String): Lookup
}

/** What to tell the user about a found product, or null if it is complete and plausible. */
fun describe(product: ScannedProduct): String? =
    when {
        product.values.empty -> "This product has no nutrition values yet. Type them in or scan the label."
        product.values.suspicious -> "Some values look wrong. Please check them."
        !product.values.complete -> "Some values are missing. Type what is missing."
        else -> null
    }
