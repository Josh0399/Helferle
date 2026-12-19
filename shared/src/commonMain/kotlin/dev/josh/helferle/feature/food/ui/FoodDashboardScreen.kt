package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.Goals
import dev.josh.helferle.feature.food.domain.average
import dev.josh.helferle.feature.food.domain.daysEndingAt
import dev.josh.helferle.feature.food.domain.firstOfMonth
import dev.josh.helferle.feature.food.domain.kcalFromMacros
import dev.josh.helferle.feature.food.domain.topFoods
import dev.josh.helferle.feature.food.domain.total
import dev.josh.helferle.feature.food.domain.totalsByDay
import kotlinx.datetime.LocalDate
import kotlin.math.roundToInt

private const val WEEK = 7

/** The overview of the Mealtracker: today, the last 7 days and this month. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FoodDashboardScreen(
    viewModel: FoodViewModel,
    aiSettings: AiSettings,
    /** False where no photos can be read, so there is nothing to set up. */
    canScan: Boolean,
    onBack: () -> Unit,
    onOpenDay: (LocalDate) -> Unit,
    onOpenMonth: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val today = viewModel.today()
    val week = remember(today) { daysEndingAt(today, WEEK) }
    val monthStart = remember(today) { firstOfMonth(today) }
    // One query covers the week and the month, also in the first days of a month.
    val entriesFlow = remember(viewModel, today) { viewModel.entries(minOf(week.first(), monthStart), today) }
    val entries by entriesFlow.collectAsStateWithLifecycle(emptyList())
    val goals by viewModel.goals.collectAsStateWithLifecycle()
    var editingGoals by rememberSaveable { mutableStateOf(false) }
    var editingLabelAi by rememberSaveable { mutableStateOf(false) }
    var askBarcode by rememberSaveable { mutableStateOf(false) }
    var barcodeLookup by remember { mutableStateOf(aiSettings.barcodeLookup) }
    var labelAi by remember {
        mutableStateOf(aiSettings.enabled && aiSettings.apiKey != null && aiSettings.labelAi)
    }

    val totals = remember(entries) { entries.totalsByDay() }
    val monthEntries = remember(entries, monthStart) { entries.filter { it.draft.day >= monthStart } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Dashboard") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (canScan) {
                        Text("AI", style = MaterialTheme.typography.labelLarge)
                        Switch(
                            checked = labelAi,
                            // Only turning it on asks first, because that is what sends photos.
                            onCheckedChange = {
                                if (it) {
                                    editingLabelAi = true
                                } else {
                                    aiSettings.labelAi = false
                                    labelAi = false
                                }
                            },
                            modifier =
                                Modifier
                                    .padding(start = 8.dp)
                                    .semantics { contentDescription = "Read labels with AI" },
                        )
                    }
                    TextButton(onClick = { editingGoals = true }) { Text("Goals") }
                },
            )
        },
    ) { innerPadding ->
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
        ) {
            DashboardCard("Today", onClick = { onOpenDay(today) }) {
                DayTotals(entries.filter { it.draft.day == today }.total(), goals)
            }
            DashboardCard("Last 7 days") {
                WeekBars(week, totals, goals.kcal)
                val average = totals.filterKeys { it in week }.average()
                Text(
                    text = average?.let { "Average ${it.kcal.roundToInt()} kcal" } ?: "Nothing logged yet",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            DashboardCard("This month", onClick = onOpenMonth) {
                val inMonth = totals.filterKeys { it >= monthStart }
                MonthAverages(inMonth.size, inMonth.average())
            }
            val top = remember(monthEntries) { monthEntries.topFoods() }
            if (top.isNotEmpty()) {
                DashboardCard("Top foods this month") {
                    top.forEach {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text(it.name, modifier = Modifier.weight(1f))
                            Text("${it.times}×", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            OutlinedButton(onClick = onOpenLibrary, modifier = Modifier.fillMaxWidth()) { Text("My foods") }
            if (canScan) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Look up barcodes online")
                        Text(
                            "Sends only the barcode number to Open Food Facts",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = barcodeLookup,
                        // Only turning it on asks first, because that is what sends something.
                        onCheckedChange = {
                            if (it) {
                                askBarcode = true
                            } else {
                                aiSettings.barcodeLookup = false
                                barcodeLookup = false
                            }
                        },
                    )
                }
            }
        }
    }

    if (askBarcode) {
        BarcodeLookupDialog(
            onTurnOn = {
                aiSettings.barcodeLookup = true
                barcodeLookup = true
                askBarcode = false
            },
            onDismiss = { askBarcode = false },
        )
    }

    if (editingLabelAi) {
        LabelAiDialog(
            usable = aiSettings.enabled && aiSettings.apiKey != null,
            onTurnOn = {
                aiSettings.labelAi = true
                labelAi = true
                editingLabelAi = false
            },
            onDismiss = { editingLabelAi = false },
        )
    }

    if (editingGoals) {
        GoalsDialog(
            initial = goals,
            onSave = {
                viewModel.saveGoals(it)
                editingGoals = false
            },
            onDismiss = { editingGoals = false },
        )
    }
}

/** Asked when the AI switch is turned on, with what is sent. */
@Composable
private fun LabelAiDialog(
    usable: Boolean,
    onTurnOn: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Read labels with AI?") },
        text = {
            Text(
                if (usable) {
                    "When your phone cannot read a label well, the photo is sent to Anthropic (Claude) with your " +
                        "API key, which costs a bit."
                } else {
                    "Turn on the AI chat and save your API key in the settings first."
                },
            )
        },
        confirmButton = {
            if (usable) TextButton(onClick = onTurnOn) { Text("Turn on") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (usable) "Cancel" else "Close") } },
    )
}

@Composable
private fun DashboardCard(
    title: String,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val body: @Composable ColumnScope.() -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (onClick != null) {
                    Text(
                        text = "Open ›",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            content()
        }
    }
    if (onClick == null) {
        Card(modifier = Modifier.fillMaxWidth(), content = body)
    } else {
        Card(onClick = onClick, modifier = Modifier.fillMaxWidth(), content = body)
    }
}

@Composable
private fun WeekBars(
    week: List<LocalDate>,
    totals: Map<LocalDate, FoodValues>,
    goal: Int?,
) {
    val kcal = week.map { totals[it]?.kcal ?: 0.0 }
    val top = maxOf(kcal.max(), (goal ?: 0).toDouble(), 1.0)
    val bar = MaterialTheme.colorScheme.primary
    val over = MaterialTheme.colorScheme.error
    val line = MaterialTheme.colorScheme.outline
    val description = week.indices.joinToString { "${week[it]}: ${kcal[it].roundToInt()} kcal" }

    Canvas(
        modifier = Modifier.fillMaxWidth().height(120.dp).semantics { contentDescription = description },
    ) {
        val slot = size.width / week.size
        val width = slot * 0.55f
        kcal.forEachIndexed { index, value ->
            val height = (value / top).toFloat() * size.height
            drawRoundRect(
                color = if (goal != null && value > goal) over else bar,
                topLeft = Offset(slot * index + (slot - width) / 2, size.height - height),
                size = Size(width, height),
                cornerRadius = CornerRadius(4.dp.toPx()),
            )
        }
        if (goal != null) {
            val y = size.height - (goal / top).toFloat() * size.height
            drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        week.forEach {
            Text(
                text =
                    it.dayOfWeek.name
                        .take(2)
                        .lowercase()
                        .replaceFirstChar(Char::uppercase),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonthAverages(
    trackedDays: Int,
    average: FoodValues?,
) {
    if (average == null) {
        Text("Nothing logged this month", style = MaterialTheme.typography.bodyMedium)
        return
    }
    Text("${average.kcal.roundToInt()} kcal per day", style = MaterialTheme.typography.headlineSmall)
    val macros = macroLine(average)
    if (macros.isNotEmpty()) Text(macros, style = MaterialTheme.typography.bodyMedium)
    Text(
        text = if (trackedDays == 1) "1 day tracked" else "$trackedDays days tracked",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun GoalsDialog(
    initial: Goals,
    onSave: (Goals) -> Unit,
    onDismiss: () -> Unit,
) {
    fun text(value: Int?) = value?.toString().orEmpty()

    var kcal by rememberSaveable { mutableStateOf(text(initial.kcal)) }
    var protein by rememberSaveable { mutableStateOf(text(initial.protein)) }
    var carbs by rememberSaveable { mutableStateOf(text(initial.carbs)) }
    var fat by rememberSaveable { mutableStateOf(text(initial.fat)) }

    // Empty means no goal; anything else has to be a whole number above 0.
    fun invalid(value: String) = value.isNotBlank() && (value.trim().toIntOrNull() ?: 0) <= 0
    val valid = listOf(kcal, protein, carbs, fat).none(::invalid)

    // With all three macros the calories are their sum and cannot be typed (4 / 4 / 9 kcal per gram).
    val macroGoals = Goals(null, protein.trim().toIntOrNull(), carbs.trim().toIntOrNull(), fat.trim().toIntOrNull())
    val derivedKcal = if (valid) macroGoals.kcalFromMacros() else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Daily goals") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Leave a field empty for no goal.", style = MaterialTheme.typography.bodySmall)
                if (derivedKcal != null) {
                    OutlinedTextField(
                        value = derivedKcal.toString(),
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Calories (kcal)") },
                        supportingText = { Text("From the macros: 4 / 4 / 9 kcal per g") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    NumberField(kcal, { kcal = it }, "Calories (kcal)", isError = invalid(kcal))
                }
                NumberField(protein, { protein = it }, "Protein (g)", isError = invalid(protein))
                NumberField(carbs, { carbs = it }, "Carbs (g)", isError = invalid(carbs))
                NumberField(fat, { fat = it }, "Fat (g)", isError = invalid(fat))
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        Goals(
                            derivedKcal ?: kcal.trim().toIntOrNull(),
                            protein.trim().toIntOrNull(),
                            carbs.trim().toIntOrNull(),
                            fat.trim().toIntOrNull(),
                        ),
                    )
                },
                enabled = valid,
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
