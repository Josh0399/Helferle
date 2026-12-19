package dev.josh.helferle.feature.shopping.receipt

import android.widget.Toast
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_close
import org.jetbrains.compose.resources.painterResource
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** What the live camera is for (ADR 0040). */
internal enum class LiveMode {
    /** Reads barcodes from the live picture and hands over the first one, with no button. */
    BARCODE,

    /** Shows the picture and takes a photo when the shutter is pressed. */
    PHOTO,
}

/**
 * A full screen camera view with CameraX. [onBarcode] gets the first valid barcode (once), [onPhoto] the file after
 * the shutter. [newPhotoFile] says where a photo goes. The camera is released when this leaves the screen.
 */
@Composable
internal fun LiveCamera(
    mode: LiveMode,
    onBarcode: (String) -> Unit,
    onPhoto: (File) -> Unit,
    newPhotoFile: () -> File,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    // The analyzer keeps running for a moment after the first hit: only one result may be delivered.
    val delivered = remember { AtomicBoolean(false) }
    val scanner = remember { barcodeScanner() }
    val imageCapture =
        remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val provider = remember { arrayOfNulls<ProcessCameraProvider>(1) }

    DisposableEffect(Unit) {
        onDispose {
            provider[0]?.unbindAll()
            analysisExecutor.shutdown()
            scanner.close()
        }
    }

    fun takePhoto() {
        if (!delivered.compareAndSet(false, true)) return
        val file = newPhotoFile()
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(),
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) = onPhoto(file)

                override fun onError(exception: ImageCaptureException) {
                    delivered.set(false)
                    file.delete()
                    Toast.makeText(context, "The photo could not be taken", Toast.LENGTH_SHORT).show()
                }
            },
        )
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val view = PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER }
                    val future = ProcessCameraProvider.getInstance(ctx)
                    future.addListener({
                        try {
                            val cameraProvider = future.get()
                            provider[0] = cameraProvider
                            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
                            val useCase =
                                if (mode == LiveMode.BARCODE) {
                                    barcodeAnalysis(scanner, analysisExecutor, delivered) { code ->
                                        mainExecutor.execute { onBarcode(code) }
                                    }
                                } else {
                                    imageCapture
                                }
                            cameraProvider.unbindAll()
                            cameraProvider.bindToLifecycle(
                                lifecycleOwner,
                                CameraSelector.DEFAULT_BACK_CAMERA,
                                preview,
                                useCase,
                            )
                        } catch (_: Exception) {
                            Toast.makeText(ctx, "The camera could not be opened", Toast.LENGTH_SHORT).show()
                            onClose()
                        }
                    }, mainExecutor)
                    view
                },
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).systemBarsPadding()) {
                Icon(painterResource(Res.drawable.ic_close), contentDescription = "Close camera", tint = Color.White)
            }
            Box(
                modifier = Modifier.align(Alignment.BottomCenter).systemBarsPadding().padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (mode == LiveMode.BARCODE) {
                    Text("Point the camera at the barcode", color = Color.White)
                } else {
                    Button(onClick = ::takePhoto) { Text("Take photo") }
                }
            }
        }
    }
}

private fun barcodeScanner(): BarcodeScanner =
    BarcodeScanning.getClient(
        BarcodeScannerOptions
            .Builder()
            .setBarcodeFormats(
                Barcode.FORMAT_EAN_13,
                Barcode.FORMAT_EAN_8,
                Barcode.FORMAT_UPC_A,
                Barcode.FORMAT_UPC_E,
            ).build(),
    )

/** Reads the newest frame whenever the last one is done (older ones are dropped) and reports the first code. */
@OptIn(ExperimentalGetImage::class)
private fun barcodeAnalysis(
    scanner: BarcodeScanner,
    executor: Executor,
    delivered: AtomicBoolean,
    onCode: (String) -> Unit,
): ImageAnalysis =
    ImageAnalysis
        .Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()
        .also { analysis ->
            analysis.setAnalyzer(executor) { frame ->
                val media = frame.image
                if (media == null || delivered.get()) {
                    frame.close()
                    return@setAnalyzer
                }
                try {
                    scanner
                        .process(InputImage.fromMediaImage(media, frame.imageInfo.rotationDegrees))
                        .addOnSuccessListener { codes ->
                            val code = codes.firstNotNullOfOrNull { it.rawValue?.takeIf(::isBarcodeNumber) }
                            if (code != null && delivered.compareAndSet(false, true)) onCode(code)
                        }.addOnCompleteListener { frame.close() }
                } catch (_: Exception) {
                    // The scanner was closed while a frame was on its way.
                    frame.close()
                }
            }
        }

/** The same rule as the photo path: 8 to 14 digits. */
internal fun isBarcodeNumber(text: String): Boolean = text.length in 8..14 && text.all(Char::isDigit)
