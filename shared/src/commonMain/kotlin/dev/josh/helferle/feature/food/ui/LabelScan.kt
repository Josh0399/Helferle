package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import dev.josh.helferle.feature.food.label.LabelReading
import dev.josh.helferle.feature.food.label.LabelValues
import dev.josh.helferle.feature.food.label.ReadLabel
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_camera
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import kotlin.random.Random

/** The scan that is running or waiting to be picked up by the form [owner]. */
data class ScanState(
    val owner: String,
    /** Null while the photo is being read. */
    val reading: LabelReading? = null,
)

/** Reads label photos. Lives in a ViewModel, so a rotation does not cancel the reading. */
class LabelScanViewModel(
    val scanner: ReceiptScanner,
    private val readLabel: ReadLabel,
) : ViewModel() {
    private val current = MutableStateFlow<ScanState?>(null)
    val state: StateFlow<ScanState?> = current.asStateFlow()
    private var job: Job? = null

    fun start(
        owner: String,
        file: String,
    ) {
        job?.cancel()
        current.value = ScanState(owner)
        job =
            viewModelScope.launch {
                try {
                    current.value = ScanState(owner, readLabel(file))
                } finally {
                    scanner.release(listOf(file))
                }
            }
    }

    fun consumed() {
        current.value = null
    }
}

/** What the nutrition block needs from a label scan: the state, and what to do when a button is pressed. */
internal class LabelScanControl(
    val scanner: ReceiptScanner,
    val busy: Boolean,
    /** Something the user should know, such as that the label could not be read. */
    val message: String?,
    /** True while the camera window is open in place of the fields. */
    val cameraOpen: Boolean,
    val open: () -> Unit,
    val closeCamera: () -> Unit,
    val onPhoto: (String) -> Unit,
    val useCameraApp: () -> Unit,
)

/**
 * Null where no photos can be read. [onValues] fills the form with what was read. With a camera window (ADR 0042) the
 * button opens it in place of the fields, otherwise the camera app is opened.
 */
@Composable
internal fun rememberLabelScan(
    scan: LabelScanViewModel?,
    onValues: (LabelValues) -> Unit,
): LabelScanControl? {
    if (scan == null) return null
    // Saveable: the answer must find its form again if Android recreated the activity behind the camera.
    val owner = rememberSaveable { Random.nextLong().toString() }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraOpen by rememberSaveable { mutableStateOf(false) }
    val state by scan.state.collectAsStateWithLifecycle()
    val openCameraApp = scan.scanner.rememberCamera { file -> if (file != null) scan.start(owner, file) }

    val mine = state?.takeIf { it.owner == owner }
    LaunchedEffect(mine) {
        val reading = mine?.reading ?: return@LaunchedEffect
        onValues(reading.values)
        message = reading.message
        scan.consumed()
    }
    return LabelScanControl(
        scanner = scan.scanner,
        busy = mine != null && mine.reading == null,
        message = message,
        cameraOpen = cameraOpen,
        open = {
            message = null
            if (scan.scanner.hasInlineLabelCamera) cameraOpen = true else openCameraApp()
        },
        closeCamera = { cameraOpen = false },
        onPhoto = { file ->
            cameraOpen = false
            scan.start(owner, file)
        },
        useCameraApp = {
            cameraOpen = false
            openCameraApp()
        },
    )
}

/** The camera icon, or a spinner of the same size while the photo is read. */
@Composable
internal fun LabelScanIcon(control: LabelScanControl) {
    if (control.busy) {
        // Same size as the icon button, so nothing jumps while reading.
        Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp).semantics { contentDescription = "Reading label" },
                strokeWidth = 2.dp,
            )
        }
    } else {
        IconButton(onClick = control.open) {
            Icon(painterResource(Res.drawable.ic_camera), contentDescription = "Scan nutrition label")
        }
    }
}

private val CameraWindowHeight = 168.dp

/**
 * kcal, protein, carbs and fat. The camera icon sits at the right of the kcal field; a tap swaps the fields for a
 * camera window with a shutter button, and the values read from the photo fill the fields again (ADR 0042).
 */
@Composable
internal fun NutritionFields(
    kcal: String,
    protein: String,
    carbs: String,
    fat: String,
    onKcal: (String) -> Unit,
    onProtein: (String) -> Unit,
    onCarbs: (String) -> Unit,
    onFat: (String) -> Unit,
    invalid: (String) -> Boolean,
    scan: LabelScanControl?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        if (scan != null && scan.cameraOpen) {
            scan.scanner.LabelCameraWindow(
                modifier = Modifier.height(CameraWindowHeight),
                onPhoto = scan.onPhoto,
                onClose = scan.closeCamera,
                onDenied = scan.useCameraApp,
            )
        } else {
            NumberField(
                kcal,
                onKcal,
                "kcal",
                Modifier.fillMaxWidth(),
                isError = invalid(kcal),
                trailingIcon = scan?.let { { LabelScanIcon(it) } },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(protein, onProtein, "Protein", Modifier.weight(1f), isError = invalid(protein))
                NumberField(carbs, onCarbs, "Carbs", Modifier.weight(1f), isError = invalid(carbs))
                NumberField(fat, onFat, "Fat", Modifier.weight(1f), isError = invalid(fat))
            }
        }
        scan?.message?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
