package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_close
import org.jetbrains.compose.resources.painterResource

private const val ZOOMED = 2.5f

/** The top of the receipt's picture as a small card. A tap opens it fullscreen. */
@Composable
internal fun ReceiptThumbnail(
    image: String,
    scanner: ReceiptScanner,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<ImageBitmap?>(null, image) { value = scanner.loadThumbnail(image) }
    val shape = RoundedCornerShape(MaterialTheme.shapes.small.topStart)
    Box(
        modifier =
            modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClickLabel = "Show receipt") { onOpen(image) },
    ) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = "Receipt picture",
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** The receipt's picture over the whole screen. It scrolls, and a double tap zooms in and out. */
@Composable
internal fun ReceiptImageDialog(
    image: String,
    scanner: ReceiptScanner,
    onDismiss: () -> Unit,
) {
    // Null while loading, empty if the picture could not be opened.
    val slices by produceState<List<ImageBitmap>?>(null, image) { value = scanner.loadFull(image) }
    var zoomed by remember(image) { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            val loaded = slices
            when {
                loaded == null -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                loaded.isEmpty() -> {
                    Text(
                        "The picture could not be opened.",
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }

                else -> {
                    BoxWithConstraints(
                        modifier =
                            Modifier.fillMaxSize().pointerInput(Unit) {
                                detectTapGestures(onDoubleTap = { zoomed = !zoomed })
                            },
                    ) {
                        val width = maxWidth * (if (zoomed) ZOOMED else 1f)
                        Box(
                            modifier =
                                Modifier
                                    .fillMaxSize()
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState()),
                        ) {
                            Column {
                                loaded.forEach { slice ->
                                    Image(
                                        bitmap = slice,
                                        contentDescription = null,
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier.width(width),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            FilledTonalIconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(painterResource(Res.drawable.ic_close), contentDescription = "Close picture")
            }
        }
    }
}
