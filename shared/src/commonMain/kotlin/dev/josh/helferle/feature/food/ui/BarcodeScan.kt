package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.food.barcode.Lookup
import dev.josh.helferle.feature.food.barcode.ProductLookup
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_barcode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import kotlin.random.Random

/** The barcode photo that is being read or waiting to be picked up by the screen [owner]. */
data class BarcodeState(
    val owner: String,
    /** The number found in the photo, null if there was none. Only meaningful once [finished]. */
    val code: String? = null,
    val finished: Boolean = false,
)

/**
 * Reads barcode photos and looks products up. Lives in a ViewModel, so a rotation does not cancel the reading. Only
 * the number leaves the device, and only if [AiSettings.barcodeLookup] is on (ADR 0036).
 */
class BarcodeScanViewModel(
    val scanner: ReceiptScanner,
    private val lookup: ProductLookup,
    private val settings: AiSettings,
) : ViewModel() {
    private val current = MutableStateFlow<BarcodeState?>(null)
    val state: StateFlow<BarcodeState?> = current.asStateFlow()
    private var job: Job? = null

    val lookupOn: Boolean get() = settings.barcodeLookup

    fun allowLookup() {
        settings.barcodeLookup = true
    }

    fun start(
        owner: String,
        file: String,
    ) {
        job?.cancel()
        current.value = BarcodeState(owner)
        job =
            viewModelScope.launch {
                try {
                    val code =
                        try {
                            scanner.readBarcode(file)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    current.value = BarcodeState(owner, code, finished = true)
                } finally {
                    scanner.release(listOf(file))
                }
            }
    }

    fun consumed() {
        current.value = null
    }

    suspend fun find(code: String): Lookup = lookup.find(code)
}

internal class BarcodeButton(
    val busy: Boolean,
    /** Something the user should know, such as that no barcode was found. */
    val message: String?,
    val open: () -> Unit,
)

/** Null where no photos can be read. [onCode] gets the number of a barcode that was read. */
@Composable
internal fun rememberBarcodeButton(
    scan: BarcodeScanViewModel?,
    onCode: (String) -> Unit,
): BarcodeButton? {
    if (scan == null) return null
    // Saveable: the answer must find its screen again if Android recreated the activity behind the camera.
    val owner = rememberSaveable { Random.nextLong().toString() }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    val state by scan.state.collectAsStateWithLifecycle()
    val latest by rememberUpdatedState(onCode)
    val openCamera = scan.scanner.rememberCamera { file -> if (file != null) scan.start(owner, file) }
    // The live camera hands over the number at once, with no photo; the photo path above is for where there is none.
    val openLive =
        scan.scanner.rememberLiveBarcode { code ->
            message = null
            latest(code)
        }

    val mine = state?.takeIf { it.owner == owner }
    LaunchedEffect(mine) {
        val read = mine?.takeIf { it.finished } ?: return@LaunchedEffect
        scan.consumed()
        val code = read.code
        if (code == null) {
            message = "No barcode found. Hold the phone closer and keep the code flat."
        } else {
            message = null
            latest(code)
        }
    }
    return BarcodeButton(busy = mine != null && !mine.finished, message = message) {
        message = null
        (openLive ?: openCamera)()
    }
}

@Composable
internal fun BarcodeIconButton(button: BarcodeButton) {
    if (button.busy) {
        // Same size as the icon button, so nothing jumps while reading.
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp).semantics { contentDescription = "Reading barcode" },
                strokeWidth = 2.dp,
            )
        }
    } else {
        IconButton(onClick = button.open) {
            Icon(painterResource(Res.drawable.ic_barcode), contentDescription = "Scan barcode")
        }
    }
}

/** Asked when the lookup is turned on, with what is sent. */
@Composable
internal fun BarcodeLookupDialog(
    onTurnOn: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Look up barcodes online?") },
        text = {
            Text(
                "When you scan a barcode that is not in your foods, the number is sent to Open Food Facts " +
                    "(openfoodfacts.org) to get the product's name and values. The photo stays on your phone. " +
                    "You can turn this off on the dashboard.",
            )
        },
        confirmButton = { TextButton(onClick = onTurnOn) { Text("Turn on") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
