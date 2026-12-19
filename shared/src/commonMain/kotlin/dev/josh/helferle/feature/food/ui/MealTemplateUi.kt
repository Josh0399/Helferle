package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.josh.helferle.core.ui.ConfirmDeleteDialog
import dev.josh.helferle.feature.food.domain.EntryDraft
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.MAX_TEMPLATE_NAME
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.MealTemplate
import dev.josh.helferle.feature.food.domain.draftTotal
import dev.josh.helferle.feature.food.domain.validated
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_close
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

/** Asks for the name of a new meal template. [onSave] only gets a name that is not empty. */
@Composable
internal fun TemplateNameDialog(
    suggestion: String = "",
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(suggestion) }
    val valid = name.isNotBlank() && name.trim().length <= MAX_TEMPLATE_NAME
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save as meal") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Logging it later adds every product again, and you can change the amounts.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name, for example Oats with milk") },
                    singleLine = true,
                    isError = name.isNotBlank() && !valid,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name.trim()) }, enabled = valid) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** The products picked so far for one meal, with their total, before they are logged. */
@Composable
internal fun MealDraftCard(
    lines: List<EntryDraft>,
    onRemove: (Int) -> Unit,
    onLogAll: () -> Unit,
    onSaveTemplate: () -> Unit,
    onDiscard: () -> Unit,
) {
    val total = lines.draftTotal()
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Your meal", style = MaterialTheme.typography.titleMedium)
            lines.forEachIndexed { index, line ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(line.name, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "${formatAmount(line.amount, line.unit)}  ·  ${line.values.kcal.roundToInt()} kcal",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { onRemove(index) }) {
                        Icon(painterResource(Res.drawable.ic_close), contentDescription = "Remove ${line.name}")
                    }
                }
            }
            TotalText(total)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onLogAll) {
                    Text(
                        if (lines.size ==
                            1
                        ) {
                            "Log 1 product"
                        } else {
                            "Log ${lines.size} products"
                        },
                    )
                }
                TextButton(onClick = onSaveTemplate) { Text("Save as meal") }
                TextButton(onClick = onDiscard) { Text("Discard") }
            }
        }
    }
}

@Composable
internal fun TotalText(total: FoodValues) {
    Text("${total.kcal.roundToInt()} kcal", style = MaterialTheme.typography.headlineSmall)
    val macros = macroLine(total)
    if (macros.isNotEmpty()) Text(macros, style = MaterialTheme.typography.bodyMedium)
}

/** A saved meal: change the amounts if needed and log every product at once. */
@Composable
internal fun TemplateStep(
    template: MealTemplate,
    day: LocalDate,
    meal: Meal,
    /** True while a meal is being put together: the products then join it instead of being logged. */
    addToMeal: Boolean,
    onLog: (List<EntryDraft>) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    val texts = remember(template) { mutableStateListOf(*template.items.map { formatValue(it.amount) }.toTypedArray()) }
    var confirmingDelete by remember { mutableStateOf(false) }
    // An untouched field keeps the exact stored amount, which may have more decimals than are shown.
    val drafts =
        template.items.mapIndexed { index, item ->
            val amount =
                if (texts[index] == formatValue(item.amount)) item.amount else parseValue(texts[index])
            amount?.let { item.toEntry(day, meal, it) }
        }
    val fine = drafts.map { it != null && runCatching { it.validated() }.isSuccess }
    val valid = fine.all { it }
    val lines = drafts.filterNotNull()

    Text(template.name, style = MaterialTheme.typography.titleLarge)
    template.items.forEachIndexed { index, item ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.bodyMedium)
                drafts[index]?.let {
                    Text(
                        "${it.values.kcal.roundToInt()} kcal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            NumberField(
                value = texts[index],
                onValueChange = { texts[index] = it },
                label = item.unit.label,
                isError = !fine[index],
                modifier = Modifier.width(120.dp),
            )
        }
    }
    if (valid) TotalText(lines.draftTotal())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onLog(lines) }, enabled = valid) { Text(if (addToMeal) "Add to meal" else "Add") }
        TextButton(onClick = onBack) { Text("Back") }
        TextButton(onClick = { confirmingDelete = true }) { Text("Delete meal") }
    }
    if (confirmingDelete) {
        ConfirmDeleteDialog(
            title = "Delete meal?",
            text = "\"${template.name}\" is removed from your saved meals. Logged entries stay as they are.",
            onConfirm = {
                confirmingDelete = false
                onDelete()
            },
            onDismiss = { confirmingDelete = false },
        )
    }
}
