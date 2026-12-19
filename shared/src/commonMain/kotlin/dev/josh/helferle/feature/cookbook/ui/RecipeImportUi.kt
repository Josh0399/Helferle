package dev.josh.helferle.feature.cookbook.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.cookbook.domain.RecipeDraft
import dev.josh.helferle.feature.cookbook.importer.ImportResult
import dev.josh.helferle.feature.cookbook.importer.RecipeImporter
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Where a recipe import stands. */
sealed interface ImportState {
    data object Idle : ImportState

    data class Working(
        val what: String,
    ) : ImportState

    data class Failed(
        val message: String,
    ) : ImportState

    /** Waits for the screen to open the editor with [draft] and call [RecipeImportViewModel.consumed]. */
    data class Done(
        val draft: RecipeDraft,
    ) : ImportState
}

private const val MAX_PHOTOS = 3

/**
 * Runs imports of recipes from a link or pictures. Lives in a ViewModel, so turning the phone does not cancel a page
 * that is being read. It saves nothing: the result is a draft for the editor (ADR 0041).
 */
class RecipeImportViewModel(
    private val importer: RecipeImporter,
    /** Null where no pictures can be picked or taken (iOS). */
    val scanner: ReceiptScanner?,
    private val settings: AiSettings,
) : ViewModel() {
    private val current = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = current.asStateFlow()

    private val shared = MutableStateFlow<String?>(null)

    /** A link that was shared to the app from a browser and waits for the import sheet to take it. */
    val sharedLink: StateFlow<String?> = shared.asStateFlow()

    private var job: Job? = null

    /** The AI can be used at all: it is on and has a key. Otherwise the switch only explains what is missing. */
    val aiUsable: Boolean get() = settings.enabled && settings.apiKey != null

    var aiOn: Boolean
        get() = aiUsable && settings.recipeAi
        set(value) {
            settings.recipeAi = value
        }

    fun offerLink(link: String) {
        shared.value = link
    }

    fun linkTaken() {
        shared.value = null
    }

    fun importLink(link: String) = run("Loading the page...") { importer.fromLink(link) }

    fun importPhotos(files: List<String>) =
        run("Reading the recipe...", release = files.take(MAX_PHOTOS)) { importer.fromPhotos(files.take(MAX_PHOTOS)) }

    fun consumed() {
        current.value = ImportState.Idle
    }

    fun cancel() {
        job?.cancel()
        current.value = ImportState.Idle
    }

    private fun run(
        what: String,
        release: List<String> = emptyList(),
        block: suspend () -> ImportResult,
    ) {
        job?.cancel()
        current.value = ImportState.Working(what)
        job =
            viewModelScope.launch {
                try {
                    current.value =
                        when (val result = block()) {
                            is ImportResult.Success -> ImportState.Done(result.draft)
                            is ImportResult.Failure -> ImportState.Failed(result.message)
                        }
                } finally {
                    // Photos taken for this import are deleted, picked ones are not touched.
                    if (release.isNotEmpty()) scanner?.release(release)
                }
            }
    }
}

/**
 * Brings a recipe in from a link or from pictures. [onDraft] gets the result, which the user then checks in the editor.
 * [initialLink] is a link shared from a browser.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeImportSheet(
    viewModel: RecipeImportViewModel,
    initialLink: String?,
    onDraft: (RecipeDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var link by rememberSaveable { mutableStateOf(initialLink.orEmpty()) }
    var aiOn by remember { mutableStateOf(viewModel.aiOn) }
    var asking by rememberSaveable { mutableStateOf(false) }
    val working = state is ImportState.Working

    LaunchedEffect(initialLink) { if (initialLink != null) viewModel.linkTaken() }
    LaunchedEffect(state) {
        (state as? ImportState.Done)?.let {
            viewModel.consumed()
            onDraft(it.draft)
        }
    }

    val scanner = viewModel.scanner
    val pickPhotos = scanner?.rememberPicker { files -> if (files.isNotEmpty()) viewModel.importPhotos(files) }
    val takePhoto = scanner?.rememberCamera { file -> if (file != null) viewModel.importPhotos(listOf(file)) }

    ModalBottomSheet(
        onDismissRequest = {
            viewModel.cancel()
            onDismiss()
        },
        sheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier =
                Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
        ) {
            Text("Import a recipe", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = { Text("Link to a recipe page") },
                singleLine = true,
                enabled = !working,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = { viewModel.importLink(link) }, enabled = link.isNotBlank() && !working) {
                Text("Import from link")
            }
            Text(
                "Pages with recipe data are read on the phone, without the AI.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Let Claude read recipes", modifier = Modifier.weight(1f))
                Switch(
                    checked = aiOn,
                    onCheckedChange = {
                        if (it) {
                            asking = true
                        } else {
                            viewModel.aiOn = false
                            aiOn = false
                        }
                    },
                    modifier = Modifier.semantics { contentDescription = "Let Claude read recipes" },
                )
            }
            if (pickPhotos != null && takePhoto != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = pickPhotos, enabled = aiOn && !working) { Text("Photo from gallery") }
                    OutlinedButton(onClick = takePhoto, enabled = aiOn && !working) { Text("Take photo") }
                }
            }
            Text(
                if (aiOn) {
                    "Pictures, and pages without recipe data, are read by Claude with your key. You check everything " +
                        "before it is saved."
                } else {
                    "Off: pictures cannot be read, and pages without recipe data are not read."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            when (val shown = state) {
                is ImportState.Working -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(shown.what)
                        TextButton(onClick = viewModel::cancel) { Text("Cancel") }
                    }
                }

                is ImportState.Failed -> {
                    Text(shown.message, color = MaterialTheme.colorScheme.error)
                }

                else -> {}
            }
        }
    }

    if (asking) {
        RecipeAiDialog(
            usable = viewModel.aiUsable,
            onTurnOn = {
                viewModel.aiOn = true
                aiOn = true
                asking = false
            },
            onDismiss = { asking = false },
        )
    }
}

/** Asked when reading recipes with the AI is turned on, with what is sent. */
@Composable
private fun RecipeAiDialog(
    usable: Boolean,
    onTurnOn: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Let Claude read recipes?") },
        text = {
            Text(
                if (usable) {
                    "For a link, the text of the page (without menus and ads) is sent to Anthropic, " +
                        "but only when the page has no recipe data that the app can read itself. " +
                        "For a picture, the picture is sent. " +
                        "Both use your API key. Nothing is saved without your check. " +
                        "You can turn this off here again."
                } else {
                    "This needs the AI turned on and an API key in the AI settings first."
                },
            )
        },
        confirmButton = { TextButton(onClick = onTurnOn, enabled = usable) { Text("Turn on") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
