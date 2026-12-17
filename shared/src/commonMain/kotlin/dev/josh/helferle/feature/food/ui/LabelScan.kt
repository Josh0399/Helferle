package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/** The Photo button of a form, with its progress and message. [onValues] fills the form. */
@Composable
internal fun PhotoButton(
    scan: LabelScanViewModel,
    onValues: (LabelValues) -> Unit,
    /** Opens the camera right away, once. For the Photo button that sits outside the form. */
    autoStart: Boolean = false,
) {
    // Saveable: the answer must find its form again if Android recreated the activity behind the camera.
    val owner = rememberSaveable { Random.nextLong().toString() }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var launched by rememberSaveable { mutableStateOf(false) }
    val state by scan.state.collectAsStateWithLifecycle()
    val openCamera = scan.scanner.rememberCamera { file -> if (file != null) scan.start(owner, file) }

    LaunchedEffect(Unit) {
        if (autoStart && !launched) {
            launched = true
            openCamera()
        }
    }
    val mine = state?.takeIf { it.owner == owner }
    LaunchedEffect(mine) {
        val reading = mine?.reading ?: return@LaunchedEffect
        onValues(reading.values)
        message = reading.message
        scan.consumed()
    }

    if (mine != null && mine.reading == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            TextButton(onClick = {}, enabled = false) { Text("Reading…") }
        }
    } else {
        IconButton(
            onClick = {
                message = null
                openCamera()
            },
        ) {
            Icon(painterResource(Res.drawable.ic_camera), contentDescription = "Scan nutrition label")
        }
    }
    message?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
