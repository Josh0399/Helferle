package dev.josh.helferle.feature.shopping.receipt

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt
import kotlin.math.tan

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
     * The photo is taken by the system camera app (no camera permission needed) into a file in the cache that is
     * lent to it through the FileProvider. It is kept for the preview until [release], or deleted at once if none
     * was taken. Opening the camera also sweeps up photos left behind by a process that was killed.
     */
    @Composable
    override fun rememberCamera(onTaken: (String?) -> Unit): () -> Unit {
        // Saveable: Android may recreate the activity while the camera app is in front.
        var pending by rememberSaveable { mutableStateOf<String?>(null) }
        val launcher =
            rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
                val name = pending
                pending = null
                if (name == null) return@rememberLauncherForActivityResult
                if (taken) {
                    onTaken(uriFor(photoFile(name)).toString())
                } else {
                    photoFile(name).delete()
                    onTaken(null)
                }
            }
        return {
            val name = "receipt-${System.currentTimeMillis()}.jpg"
            val file = photoFile(name)
            file.parentFile?.mkdirs()
            file.parentFile?.listFiles()?.forEach { it.delete() }
            pending = name
            try {
                launcher.launch(uriFor(file))
            } catch (_: ActivityNotFoundException) {
                pending = null
                Toast.makeText(context, "No camera app found", Toast.LENGTH_SHORT).show()
            }
        }
    }

    @Composable
    override fun rememberLiveBarcode(onCode: (String) -> Unit): () -> Unit {
        val scope = rememberCoroutineScope()
        // Without the permission the system camera takes a photo and the same model reads it.
        val systemCamera =
            rememberCamera { file ->
                if (file != null) {
                    scope.launch {
                        try {
                            val code = readBarcode(file)
                            if (code != null) onCode(code) else toast("No barcode found")
                        } finally {
                            release(listOf(file))
                        }
                    }
                }
            }
        return rememberLive(onBarcode = onCode, fallback = systemCamera)
    }

    override val hasInlineLabelCamera: Boolean get() = true

    /**
     * The camera window of the label scan (ADR 0042). The permission is asked once when the window opens; if it is
     * refused, [onDenied] is called, so the caller can open the camera app instead.
     */
    @Composable
    override fun LabelCameraWindow(
        modifier: Modifier,
        onPhoto: (String) -> Unit,
        onClose: () -> Unit,
        onDenied: () -> Unit,
    ) {
        var granted by remember {
            mutableStateOf(
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED,
            )
        }
        val permission =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (ok) {
                    granted = true
                } else {
                    toast("No camera permission, so the camera app opens instead")
                    onDenied()
                }
            }
        LaunchedEffect(Unit) { if (!granted) permission.launch(Manifest.permission.CAMERA) }
        if (granted) {
            InlineLabelCamera(
                modifier = modifier,
                newPhotoFile = {
                    val file = photoFile("receipt-${System.currentTimeMillis()}.jpg")
                    file.parentFile?.mkdirs()
                    // Like the system camera path: photos left behind by a killed process are swept up.
                    file.parentFile?.listFiles()?.forEach { it.delete() }
                    file
                },
                onPhoto = { onPhoto(uriFor(it).toString()) },
                onClose = onClose,
            )
        }
    }

    /** Opens the full screen barcode camera, after asking for the camera permission once. */
    @Composable
    private fun rememberLive(
        onBarcode: (String) -> Unit,
        fallback: () -> Unit,
    ): () -> Unit {
        // Saveable: the camera stays open if the activity is recreated, for example by turning the phone.
        var showing by rememberSaveable { mutableStateOf(false) }
        val permission =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                if (granted) {
                    showing = true
                } else {
                    toast("No camera permission, so the camera app opens instead")
                    fallback()
                }
            }
        if (showing) {
            LiveBarcodeCamera(
                onBarcode = {
                    showing = false
                    onBarcode(it)
                },
                onClose = { showing = false },
            )
        }
        return {
            val granted =
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED
            if (granted) showing = true else permission.launch(Manifest.permission.CAMERA)
        }
    }

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

    private fun photoFile(name: String): File = File(File(context.cacheDir, PHOTO_DIR), name)

    private fun uriFor(file: File): Uri = FileProvider.getUriForFile(context, authority, file)

    private val authority: String get() = "${context.packageName}.receipts"

    /** Decodes the image upright. A camera stores a photo as the sensor saw it and notes the rotation in EXIF. */
    private fun decode(
        uri: Uri,
        maxShortSide: Int = MAX_SHORT_SIDE,
    ): Bitmap {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options()
        // Photos from big sensors are halved until they fit; screenshots are narrow and stay as they are.
        options.inSampleSize = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / options.inSampleSize > maxShortSide) {
            options.inSampleSize *= 2
        }
        val bitmap =
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
                ?: error("Image could not be opened")
        val orientation =
            resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }
        val degrees =
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> return bitmap
            }
        val matrix = Matrix().apply { postRotate(degrees) }
        val upright = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (upright !== bitmap) bitmap.recycle()
        return upright
    }

    /** A small picture (from a messenger or the web) has print too small for the recogniser, so it is scaled up. */
    private fun enlargeIfSmall(bitmap: Bitmap): Bitmap {
        if (bitmap.width >= MIN_WIDTH) return bitmap
        val height = (bitmap.height.toLong() * ENLARGED_WIDTH / bitmap.width).toInt()
        val enlarged = Bitmap.createScaledBitmap(bitmap, ENLARGED_WIDTH, height, true)
        if (enlarged !== bitmap) bitmap.recycle()
        return enlarged
    }

    /**
     * A receipt screenshot is very tall (about 960 x 6000 px). The recogniser shrinks big images, which makes
     * the small print unreadable (dots for commas, lost prices). So the image is read in tiles and the lines are
     * joined again. Tiles overlap, and every line is taken from the one tile whose core it sits in.
     */
    override suspend fun readRows(file: String): List<String> =
        withContext(Dispatchers.Default) { read(enlargeIfSmall(decode(Uri.parse(file)))) }

    override suspend fun readLabelRows(file: String): List<String> =
        withContext(Dispatchers.Default) { read(enlargeIfSmall(decode(Uri.parse(file))), straighten = true) }

    /** The bundled ML Kit model reads the photo on the device, like the text recognition (ADR 0036). */
    override suspend fun readBarcode(file: String): String? =
        withContext(Dispatchers.Default) {
            val bitmap = decode(Uri.parse(file))
            val options =
                BarcodeScannerOptions
                    .Builder()
                    .setBarcodeFormats(
                        Barcode.FORMAT_EAN_13,
                        Barcode.FORMAT_EAN_8,
                        Barcode.FORMAT_UPC_A,
                        Barcode.FORMAT_UPC_E,
                    ).build()
            val scanner = BarcodeScanning.getClient(options)
            try {
                val codes =
                    suspendCancellableCoroutine { continuation ->
                        scanner
                            .process(InputImage.fromBitmap(bitmap, 0))
                            .addOnSuccessListener { continuation.resume(it) }
                            .addOnFailureListener { continuation.resumeWithException(it) }
                    }
                codes.mapNotNull { it.rawValue }.firstOrNull { it.length in 8..14 && it.all(Char::isDigit) }
            } finally {
                scanner.close()
                bitmap.recycle()
            }
        }

    override suspend fun loadThumbnail(file: String): ImageBitmap? =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = decode(Uri.parse(file), THUMBNAIL_SHORT_SIDE)
                // Only the top is shown, so the rest of a tall receipt is not kept in memory.
                val height = minOf(bitmap.height, bitmap.width * 2)
                val top = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, height)
                if (top !== bitmap) bitmap.recycle()
                top.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }

    override suspend fun loadFull(file: String): List<ImageBitmap> =
        withContext(Dispatchers.IO) {
            try {
                val bitmap = decode(Uri.parse(file))
                if (bitmap.height <= SLICE_HEIGHT) return@withContext listOf(bitmap.asImageBitmap())
                val slices =
                    (0 until bitmap.height step SLICE_HEIGHT).map { top ->
                        val height = minOf(SLICE_HEIGHT, bitmap.height - top)
                        Bitmap.createBitmap(bitmap, 0, top, bitmap.width, height).asImageBitmap()
                    }
                bitmap.recycle()
                slices
            } catch (_: Exception) {
                emptyList()
            }
        }

    override suspend fun loadForUpload(file: String): List<ByteArray> =
        withContext(Dispatchers.IO) {
            var bitmap = decode(Uri.parse(file))
            if (bitmap.width > UPLOAD_MAX_WIDTH) {
                val height = (bitmap.height.toLong() * UPLOAD_MAX_WIDTH / bitmap.width).toInt()
                val scaled = Bitmap.createScaledBitmap(bitmap, UPLOAD_MAX_WIDTH, height, true)
                bitmap.recycle()
                bitmap = scaled
            }
            val slices = mutableListOf<ByteArray>()
            var top = 0
            while (true) {
                val bottom = minOf(top + UPLOAD_SLICE_HEIGHT, bitmap.height)
                val slice = Bitmap.createBitmap(bitmap, 0, top, bitmap.width, bottom - top)
                val out = ByteArrayOutputStream()
                slice.compress(Bitmap.CompressFormat.JPEG, UPLOAD_JPEG_QUALITY, out)
                slices += out.toByteArray()
                if (slice !== bitmap) slice.recycle()
                if (bottom == bitmap.height) break
                top = bottom - UPLOAD_SLICE_OVERLAP
            }
            bitmap.recycle()
            slices
        }

    override fun release(files: List<String>) {
        files.map(Uri::parse).filter { it.authority == authority }.forEach { uri ->
            uri.lastPathSegment?.let { photoFile(it).delete() }
        }
    }

    private suspend fun read(
        bitmap: Bitmap,
        straighten: Boolean = false,
    ): List<String> {
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val fragments = mutableListOf<TextFragment>()
            val centers = mutableListOf<Int>()
            val angles = mutableListOf<Float>()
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
                val lines = text.textBlocks.flatMap { it.lines }
                // Single words say little about the tilt of the page.
                angles += lines.filter { it.elements.size > 1 }.map { it.angle }
                lines
                    .flatMap { it.elements }
                    .forEach { word ->
                        val box = word.boundingBox ?: return@forEach
                        val center = from + (box.top + box.bottom) / 2
                        if (center in start until coreEnd || (coreEnd == bitmap.height && center >= start)) {
                            fragments += TextFragment(word.text, box.left, from + box.top, from + box.bottom)
                            centers += box.centerX()
                        }
                    }
                tile.recycle()
                start = coreEnd
            }
            if (!straighten || angles.isEmpty()) return joinRows(fragments)
            val slope = tan(Math.toRadians(angles.sorted()[angles.size / 2].toDouble()))
            return joinRows(
                fragments.mapIndexed { index, fragment ->
                    val shift = (centers[index] * slope).roundToInt()
                    fragment.copy(top = fragment.top - shift, bottom = fragment.bottom - shift)
                },
            )
        } finally {
            recognizer.close()
            bitmap.recycle()
        }
    }
}

private const val PHOTO_DIR = "receipts"
private const val MAX_SHORT_SIDE = 2400
private const val MIN_WIDTH = 700
private const val ENLARGED_WIDTH = 1400
private const val THUMBNAIL_SHORT_SIDE = 400
private const val SLICE_HEIGHT = 2048
private const val UPLOAD_MAX_WIDTH = 1280
private const val UPLOAD_SLICE_HEIGHT = 2400
private const val UPLOAD_SLICE_OVERLAP = 120
private const val UPLOAD_JPEG_QUALITY = 85
private const val TILE_CORE = 1200
private const val TILE_OVERLAP = 80
