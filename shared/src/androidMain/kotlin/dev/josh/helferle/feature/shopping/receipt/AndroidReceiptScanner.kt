package dev.josh.helferle.feature.shopping.receipt

import android.content.Context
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

    override suspend fun readRows(file: String): List<String> {
        val image = InputImage.fromFilePath(context, Uri.parse(file))
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val text =
                suspendCancellableCoroutine { continuation ->
                    recognizer
                        .process(image)
                        .addOnSuccessListener { continuation.resume(it) }
                        .addOnFailureListener { continuation.resumeWithException(it) }
                }
            val fragments =
                text.textBlocks
                    .flatMap { it.lines }
                    .mapNotNull { line ->
                        line.boundingBox?.let { box -> TextFragment(line.text, box.left, box.top, box.bottom) }
                    }
            return joinRows(fragments)
        } finally {
            recognizer.close()
        }
    }
}
