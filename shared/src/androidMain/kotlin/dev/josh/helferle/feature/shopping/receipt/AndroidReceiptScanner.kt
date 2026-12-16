package dev.josh.helferle.feature.shopping.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Reads receipt screenshots with ML Kit's bundled Latin text model (ADR 0025). The model ships inside the
 * app, so nothing is downloaded and the image never leaves the device.
 */
class AndroidReceiptScanner(
    private val context: Context,
) : ReceiptScanner {
    @Composable
    override fun rememberPicker(onPicked: (List<String>) -> Unit): () -> Unit {
        val launcher =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                onPicked(uris.map { it.toString() })
            }
        return { launcher.launch(arrayOf("image/*")) }
    }

    /**
     * A receipt screenshot is very tall (about 960 x 6000 px). The recogniser shrinks big images, which makes
     * the small print unreadable (dots for commas, lost prices). So the image is read in tiles and the lines are
     * joined again. Tiles overlap, and every line is taken from the one tile whose core it sits in.
     */
    override suspend fun readRows(file: String): List<String> {
        val bitmap =
            context.contentResolver.openInputStream(Uri.parse(file))?.use { BitmapFactory.decodeStream(it) }
                ?: error("Image could not be opened")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val fragments = mutableListOf<TextFragment>()
            var start = 0
            while (start < bitmap.height) {
                val coreEnd = minOf(start + TILE_CORE, bitmap.height)
                val from = maxOf(start - TILE_OVERLAP, 0)
                val to = minOf(coreEnd + TILE_OVERLAP, bitmap.height)
                val tile = Bitmap.createBitmap(bitmap, 0, from, bitmap.width, to - from)
                val text =
                    suspendCancellableCoroutine { continuation ->
                        recognizer
                            .process(InputImage.fromBitmap(tile, 0))
                            .addOnSuccessListener { continuation.resume(it) }
                            .addOnFailureListener { continuation.resumeWithException(it) }
                    }
                // Words, not lines: the recogniser sometimes returns stacked lines as one tall block, which
                // would glue neighbouring receipt rows together.
                text.textBlocks
                    .flatMap { it.lines }
                    .flatMap { it.elements }
                    .forEach { word ->
                        val box = word.boundingBox ?: return@forEach
                        val center = from + (box.top + box.bottom) / 2
                        if (center in start until coreEnd || (coreEnd == bitmap.height && center >= start)) {
                            fragments += TextFragment(word.text, box.left, from + box.top, from + box.bottom)
                        }
                    }
                tile.recycle()
                start = coreEnd
            }
            return joinRows(fragments)
        } finally {
            recognizer.close()
            bitmap.recycle()
        }
    }
}

private const val TILE_CORE = 1200
private const val TILE_OVERLAP = 80
