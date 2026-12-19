package dev.josh.helferle.feature.shopping.receipt

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap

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

    /**
     * Returns a function that opens a live camera over the screen and calls [onCode] with the first barcode it sees,
     * with no photo button (ADR 0040). Null where there is no live camera: use [rememberCamera] and [readBarcode].
     * If the user refuses the camera permission, the implementation falls back to the system camera itself.
     */
    @Composable
    fun rememberLiveBarcode(onCode: (String) -> Unit): (() -> Unit)? = null

    /** True where [LabelCameraWindow] shows a camera (ADR 0042). Otherwise use [rememberCamera]. */
    val hasInlineLabelCamera: Boolean get() = false

    /**
     * A camera window inside the screen with a shutter button below it, for a photo of a nutrition label. [onPhoto]
     * gets the photo like [rememberCamera] does, so it goes through the same reading and [release]. [onClose] is the
     * window's own close button; [onDenied] is called when the camera permission is refused.
     */
    @Composable
    fun LabelCameraWindow(
        modifier: Modifier,
        onPhoto: (String) -> Unit,
        onClose: () -> Unit,
        onDenied: () -> Unit,
    ) {}

    /** Reads the picked image or taken photo and returns its text as rows, top to bottom (see [joinRows]). */
    suspend fun readRows(file: String): List<String>

    /**
     * Like [readRows], for a photo of a nutrition label. Such a photo is rarely held straight, and even a small tilt
     * puts a number from the right of the table into the row above or below its name.
     */
    suspend fun readLabelRows(file: String): List<String> = readRows(file)

    /** The barcode (8 to 14 digits) in the photo, or null if there is none or it cannot be read. */
    suspend fun readBarcode(file: String): String? = null

    /** A small, upright version of the picture for a preview, or null if it cannot be opened. */
    suspend fun loadThumbnail(file: String): ImageBitmap?

    /**
     * The picture for the fullscreen view, upright, as slices from top to bottom: a tall screenshot in one piece
     * can be bigger than what the GPU draws. Empty if it cannot be opened.
     */
    suspend fun loadFull(file: String): List<ImageBitmap>

    /**
     * The picture for the AI: upright, scaled down and cut into JPEG slices from top to bottom. The files are
     * encoded anew, so metadata of the original (such as a photo's location) is not in them.
     */
    suspend fun loadForUpload(file: String): List<ByteArray>

    /** The import that used [files] is over. Photos the app took for it are deleted, picked images are not touched. */
    fun release(files: List<String>)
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
