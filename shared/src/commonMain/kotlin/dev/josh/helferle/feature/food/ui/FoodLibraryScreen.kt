package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.EmptyState
import dev.josh.helferle.core.ui.SwipeToTrashBox
import dev.josh.helferle.core.ui.TrashButton
import dev.josh.helferle.core.ui.TrashEntry
import dev.josh.helferle.core.ui.TrashSheet
import dev.josh.helferle.feature.food.domain.Food
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

private const val NEW_FOOD = ""

/** The user's own food database: search, add, edit, and a trash. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodLibraryScreen(
    viewModel: FoodViewModel,
    scan: LabelScanViewModel?,
    barcodeScan: BarcodeScanViewModel?,
    onBack: () -> Unit,
) {
    val foods by viewModel.foods.collectAsStateWithLifecycle()
    val trash by viewModel.trash.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    // Null: the editor is closed. NEW_FOOD: a new food. Otherwise the id of the food being edited.
    var editing by rememberSaveable { mutableStateOf<String?>(null) }

    val deleteWithUndo: (Food) -> Unit = { food ->
        viewModel.deleteFood(food.id)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result =
                snackbarHostState.showSnackbar(
                    message = "\"${food.draft.name}\" moved to trash",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Long,
                )
            if (result == SnackbarResult.ActionPerformed) viewModel.restoreFood(food.id)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("My foods") },
                navigationIcon = { BackButton(onBack) },
                actions = { TrashButton(onClick = { showTrash = true }) },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editing = NEW_FOOD },
                icon = { Icon(painterResource(Res.drawable.ic_add), contentDescription = null) },
                text = { Text("New food") },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            if (foods.isEmpty()) {
                EmptyState(title = "No foods yet", text = "Add what you eat often, with its calories per 100 g.")
            } else {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search name or brand") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.extraLarge,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
                val wanted = query.trim()
                val shown =
                    foods.filter {
                        it.draft.name.contains(wanted, true) ||
                            it.draft.brand?.contains(wanted, true) == true
                    }
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(shown, key = { it.id }) { food ->
                        SwipeToTrashBox(onDelete = { deleteWithUndo(food) }, modifier = Modifier.animateItem()) {
                            ListItem(
                                modifier = Modifier.clickable { editing = food.id },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                                supportingContent = {
                                    val kcal =
                                        food.draft.per100.kcal
                                            .roundToInt()
                                    val facts = "$kcal kcal / 100 ${food.draft.unit.label}"
                                    Text(listOfNotNull(food.draft.brand, facts).joinToString("  ·  "))
                                },
                            ) {
                                Text(food.draft.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { id ->
        val existing = foods.firstOrNull { it.id == id }
        // After process death the foods load a moment later; the form must not open empty before that.
        if (id == NEW_FOOD || existing != null) {
            ModalBottomSheet(
                onDismissRequest = { editing = null },
                sheetState =
                    rememberBottomSheetState(
                        initialValue = SheetValue.Hidden,
                        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                    ),
            ) {
                Column(
                    modifier =
                        Modifier
                            .imePadding()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                ) {
                    FoodForm(
                        title = if (existing == null) "New food" else "Edit food",
                        initial = existing?.draft,
                        initialName = "",
                        saveLabel = "Save",
                        scan = scan,
                        barcodeScan = barcodeScan,
                        initialBarcode = null,
                        foodWithBarcode = { code -> foods.firstOrNull { it.draft.barcode == code } },
                        onSave = { draft ->
                            if (existing == null) viewModel.addFood(draft) else viewModel.updateFood(existing.id, draft)
                            editing = null
                        },
                        onCancel = { editing = null },
                    )
                }
            }
        }
    }

    if (showTrash) {
        TrashSheet(
            entries = trash.map { TrashEntry(it.id, it.draft.name) },
            noun = "foods",
            title = "Deleted foods",
            deleteForeverNote = "What you logged with it stays in your diary.",
            onRestore = viewModel::restoreFood,
            onDeleteForever = viewModel::deleteFoodForever,
            onEmptyTrash = viewModel::emptyTrash,
            onDismiss = { showTrash = false },
        )
    }
}
