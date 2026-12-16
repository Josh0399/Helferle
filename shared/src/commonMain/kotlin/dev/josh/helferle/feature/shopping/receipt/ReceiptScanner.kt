package dev.josh.helferle.feature.shopping.receipt

import androidx.compose.runtime.Composable

/** A piece of recognised text and where it sits in the image (pixels, top left is 0,0). */
data class TextFragment(
    val text: String,
    val left: Int,
    val top: Int,
    val bottom: Int,
)

/** The platform part of the receipt import: picking or taking a picture and reading its text on the device. */
interface ReceiptScanner {
    /** Returns a function that opens the system picker for one or more images. [onPicked] gets an empty list if nothing was picked. */
    @Composable
    fun rememberPicker(onPicked: (List<String>) -> Unit): () -> Unit

    /** Returns a function that opens the system camera. [onTaken] gets the photo, or null if none was taken. */
    @Composable
    fun rememberCamera(onTaken: (String?) -> Unit): () -> Unit

    /** Reads the picked image or taken photo and returns its text as rows, top to bottom (see [joinRows]). */
    suspend fun readRows(file: String): List<String>
}

private const val SAME_ROW = 0.5

/**
 * Puts text fragments that sit at the same height into one row, so "Bananen" and "1,27 A" from two columns
 * become "Bananen 1,27 A". Rows come top to bottom, fragments in a row left to right.
 */
fun joinRows(fragments: List<TextFragment>): List<String> {
    val rows = mutableListOf<MutableList<TextFragment>>()
    var rowCenter = 0.0
    var rowHeight = 0.0
    for (fragment in fragments.filter { it.text.isNotBlank() }.sortedBy { it.top + it.bottom }) {
        val center = (fragment.top + fragment.bottom) / 2.0
        val height = (fragment.bottom - fragment.top).toDouble()
        if (rows.isNotEmpty() && kotlin.math.abs(center - rowCenter) <= maxOf(rowHeight, height) * SAME_ROW) {
            rows.last() += fragment
            val count = rows.last().size
            rowCenter += (center - rowCenter) / count
            rowHeight = maxOf(rowHeight, height)
        } else {
            rows += mutableListOf(fragment)
            rowCenter = center
            rowHeight = height
        }
    }
    return rows.map { row -> row.sortedBy { it.left }.joinToString(" ") { it.text.trim() } }
}
