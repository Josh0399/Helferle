package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.SwipeToTrashBox
import dev.josh.helferle.feature.food.domain.FoodEntry
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.toTemplateItem
import dev.josh.helferle.feature.food.domain.total
import dev.josh.helferle.feature.food.domain.validated
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number
import kotlinx.datetime.plus
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

private const val MILLIS_PER_DAY = 86_400_000L

internal fun dayLabel(
    day: LocalDate,
    today: LocalDate,
): String =
    when (day) {
        today -> "Today"

        today.plus(DatePeriod(days = -1)) -> "Yesterday"

        today.plus(DatePeriod(days = 1)) -> "Tomorrow"

        else -> "${day.dayOfWeek.name.take(
            3,
        ).lowercase().replaceFirstChar(Char::uppercase)} ${day.day}.${day.month.number}.${day.year}"
    }

/** What was eaten on one day, by meal. A swipe to the left deletes an entry, with undo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodDayScreen(
    viewModel: FoodViewModel,
    scan: LabelScanViewModel?,
    barcodeScan: BarcodeScanViewModel?,
    day: LocalDate,
    onBack: () -> Unit,
    onOpenDashboard: () -> Unit,
    onChangeDay: (LocalDate) -> Unit,
) {
    val entriesFlow = remember(viewModel, day) { viewModel.entries(day, day) }
    val entries by entriesFlow.collectAsStateWithLifecycle(emptyList())
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var addingTo by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    // A long press selects entries; while some are selected a tap toggles instead of editing.
    var selectedIds by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var namingTemplate by rememberSaveable { mutableStateOf(false) }
    val selected = entries.filter { it.id in selectedIds }

    fun toggle(id: String) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun withUndo(
        message: String,
        undo: () -> Unit,
    ) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result =
                snackbarHostState.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) undo()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Mealtracker") },
                navigationIcon = { BackButton(onBack) },
                actions = { TextButton(onClick = onOpenDashboard) { Text("Dashboard") } },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (selected.isNotEmpty()) {
                SelectionBar(
                    selected = selected,
                    onSaveTemplate = { namingTemplate = true },
                    onDelete = {
                        // Soft delete with undo, like the swipe (no confirmation needed, ADR 0006).
                        val ids = selected.map { it.id }
                        viewModel.deleteEntries(ids)
                        selectedIds = emptyList()
                        withUndo(if (ids.size == 1) "1 entry deleted" else "${ids.size} entries deleted") {
                            ids.forEach(viewModel::restoreEntry)
                        }
                    },
                    onClear = { selectedIds = emptyList() },
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            item(key = "header") {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    Stepper(
                        label = dayLabel(day, viewModel.today()),
                        onPrevious = { onChangeDay(day.plus(DatePeriod(days = -1))) },
                        onNext = { onChangeDay(day.plus(DatePeriod(days = 1))) },
                        onLabelClick = { pickingDate = true },
                    )
                    DayTotals(entries.total(), goals)
                }
            }
            Meal.entries.forEach { meal ->
                val ofMeal = entries.filter { it.draft.meal == meal }
                item(key = "meal-${meal.code}") {
                    MealHeader(meal, ofMeal, onAdd = { addingTo = meal.code })
                }
                if (ofMeal.isEmpty()) {
                    item(key = "copy-${meal.code}") {
                        TextButton(
                            onClick = {
                                viewModel.copyFromDayBefore(day, meal) { ids ->
                                    if (ids.isEmpty()) {
                                        scope.launch {
                                            snackbarHostState.currentSnackbarData?.dismiss()
                                            snackbarHostState.showSnackbar("Nothing logged the day before")
                                        }
                                    } else {
                                        withUndo("${meal.label} copied") { viewModel.deleteEntries(ids) }
                                    }
                                }
                            },
                            modifier = Modifier.padding(horizontal = 8.dp),
                        ) { Text("Same as the day before") }
                    }
                }
                items(ofMeal, key = { it.id }) { entry ->
                    SwipeToTrashBox(
                        onDelete = {
                            viewModel.deleteEntries(listOf(entry.id))
                            withUndo("\"${entry.draft.name}\" deleted") { viewModel.restoreEntry(entry.id) }
                        },
                        modifier = Modifier.animateItem(),
                    ) {
                        EntryRow(
                            entry = entry,
                            selected = entry.id in selectedIds,
                            onClick = { if (selected.isEmpty()) editingId = entry.id else toggle(entry.id) },
                            onLongClick = { toggle(entry.id) },
                        )
                    }
                }
            }
        }
    }

    addingTo?.let { code ->
        AddFoodSheet(viewModel, scan, barcodeScan, day, Meal.fromCode(code), onDismiss = { addingTo = null })
    }

    entries.firstOrNull { it.id == editingId }?.let { entry ->
        EditEntryDialog(
            entry = entry,
            onSave = { meal, amount ->
                viewModel.changeEntry(entry, meal, amount)
                editingId = null
            },
            onDismiss = { editingId = null },
        )
    }

    if (namingTemplate) {
        TemplateNameDialog(
            onSave = { name ->
                namingTemplate = false
                viewModel.saveTemplate(name, selected.map { it.draft.toTemplateItem() }) {
                    selectedIds = emptyList()
                    scope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar("Saved as meal \"$name\"")
                    }
                }
            },
            onDismiss = { namingTemplate = false },
        )
    }

    if (pickingDate) {
        // The Material date picker works with UTC midnight in epoch millis.
        val state = rememberDatePickerState(initialSelectedDateMillis = day.toEpochDays() * MILLIS_PER_DAY)
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        state.selectedDateMillis?.let { onChangeDay(LocalDate.fromEpochDays(it / MILLIS_PER_DAY)) }
                        pickingDate = false
                    },
                ) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = state)
        }
    }
}

@Composable
private fun MealHeader(
    meal: Meal,
    entries: List<FoodEntry>,
    onAdd: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 16.dp),
    ) {
        Text(meal.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (entries.isNotEmpty()) {
            Text(
                "${entries.total().kcal.roundToInt()} kcal",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onAdd) {
            Icon(painterResource(Res.drawable.ic_add), contentDescription = "Add to ${meal.label}")
        }
    }
}

/** The total of the selected entries, live, and what can be done with them. */
@Composable
private fun SelectionBar(
    selected: List<FoodEntry>,
    onSaveTemplate: () -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text(
                if (selected.size == 1) "1 selected" else "${selected.size} selected",
                style = MaterialTheme.typography.labelLarge,
            )
            TotalText(selected.total())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSaveTemplate) { Text("Save as meal") }
                TextButton(onClick = onDelete) { Text("Delete") }
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EntryRow(
    entry: FoodEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors =
            ListItemDefaults.colors(
                containerColor =
                    if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
            ),
        supportingContent = {
            val macros = macroLine(entry.draft.values)
            val amount = formatAmount(entry.draft.amount, entry.draft.unit)
            Text(if (macros.isEmpty()) amount else "$amount  ·  $macros")
        },
        trailingContent = { Text(entry.kcalText()) },
    ) {
        Text(entry.draft.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun EditEntryDialog(
    entry: FoodEntry,
    onSave: (Meal, Double) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable(entry.id) { mutableStateOf(formatValue(entry.draft.amount)) }
    var meal by rememberSaveable(entry.id) { mutableStateOf(entry.draft.meal) }
    // An untouched field keeps the exact stored amount, which may have more decimals than are shown.
    val amount = if (text == formatValue(entry.draft.amount)) entry.draft.amount else parseValue(text)
    val valid =
        amount != null &&
            runCatching {
                entry.draft
                    .copy(
                        amount = amount,
                        values = entry.draft.values * (amount / entry.draft.amount),
                    ).validated()
            }.isSuccess

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(entry.draft.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField(text, { text = it }, "Amount (${entry.draft.unit.label})", isError = !valid)
                Meal.entries.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach {
                            FilterChip(selected = meal == it, onClick = { meal = it }, label = { Text(it.label) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (amount != null) onSave(meal, amount) }, enabled = valid) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
