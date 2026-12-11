package dev.josh.helferle.feature.todo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoPriority
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_calendar
import helferle.shared.generated.resources.ic_close
import helferle.shared.generated.resources.ic_delete
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

private const val MILLIS_PER_DAY = 86_400_000L

/** Bottom sheet to edit all fields of a todo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TodoEditorSheet(
    initial: TodoDraft,
    today: LocalDate?,
    onSave: (TodoDraft) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(initial) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(text = "Edit todo", style = MaterialTheme.typography.titleLarge)

            OutlinedTextField(
                value = draft.title,
                onValueChange = { draft = draft.copy(title = it) },
                label = { Text("Title") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = draft.notes.orEmpty(),
                onValueChange = { draft = draft.copy(notes = it) },
                label = { Text("Notes") },
                minLines = 2,
                maxLines = 5,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            DueChips(
                draft = draft,
                today = today,
                onPickDate = { showDatePicker = true },
                onPickTime = { showTimePicker = true },
                onClearDate = { draft = draft.copy(dueDate = null, dueTime = null) },
                onClearTime = { draft = draft.copy(dueTime = null) },
            )

            PrioritySelector(
                selected = draft.priority,
                onSelect = { draft = draft.copy(priority = it) },
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onDelete) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_delete),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error,
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("Move to trash", color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.weight(1f))
                Button(
                    onClick = { onSave(draft) },
                    enabled = draft.title.isNotBlank(),
                ) {
                    Text("Save")
                }
            }
        }
    }

    if (showDatePicker) {
        DueDatePickerDialog(
            initial = draft.dueDate ?: today,
            onConfirm = {
                draft = draft.copy(dueDate = it)
                showDatePicker = false
            },
            onDismiss = { showDatePicker = false },
        )
    }

    if (showTimePicker) {
        DueTimePickerDialog(
            initial = draft.dueTime,
            onConfirm = {
                draft = draft.copy(dueTime = it)
                showTimePicker = false
            },
            onDismiss = { showTimePicker = false },
        )
    }
}

@Composable
private fun DueChips(
    draft: TodoDraft,
    today: LocalDate?,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    onClearDate: () -> Unit,
    onClearTime: () -> Unit,
) {
    val date = draft.dueDate
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        InputChip(
            selected = date != null,
            onClick = onPickDate,
            label = {
                Text(
                    when {
                        date == null -> "Add due date"
                        today == null -> date.toString()
                        else -> dueLabel(date, null, today).text
                    },
                )
            },
            leadingIcon = { ChipIcon(Res.drawable.ic_calendar) },
            trailingIcon = date?.let { { ClearButton(onClearDate) } },
        )
        // A time only makes sense together with a date (domain rule).
        if (date != null) {
            val time = draft.dueTime
            InputChip(
                selected = time != null,
                onClick = onPickTime,
                label = { Text(time?.toString() ?: "Add time") },
                trailingIcon = time?.let { { ClearButton(onClearTime) } },
            )
        }
    }
}

@Composable
private fun PrioritySelector(
    selected: TodoPriority,
    onSelect: (TodoPriority) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Priority", style = MaterialTheme.typography.labelLarge)
        val options = TodoPriority.entries
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, priority ->
                SegmentedButton(
                    selected = priority == selected,
                    onClick = { onSelect(priority) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) {
                    Text(priority.label)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DueDatePickerDialog(
    initial: LocalDate?,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    // The Material date picker works with UTC midnight in epoch millis.
    val state = rememberDatePickerState(initialSelectedDateMillis = initial?.let { it.toEpochDays() * MILLIS_PER_DAY })
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onConfirm(LocalDate.fromEpochDays(it / MILLIS_PER_DAY)) } },
                enabled = state.selectedDateMillis != null,
            ) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state = state)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DueTimePickerDialog(
    initial: LocalTime?,
    onConfirm: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    val state =
        rememberTimePickerState(
            initialHour = initial?.hour ?: 9,
            initialMinute = initial?.minute ?: 0,
            is24Hour = true,
        )
    BasicAlertDialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TimePicker(state = state)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onConfirm(LocalTime(state.hour, state.minute)) }) { Text("OK") }
                }
            }
        }
    }
}

@Composable
private fun ChipIcon(resource: DrawableResource) {
    Icon(painter = painterResource(resource), contentDescription = null, modifier = Modifier.size(18.dp))
}

@Composable
private fun ClearButton(onClick: () -> Unit) {
    Icon(
        painter = painterResource(Res.drawable.ic_close),
        contentDescription = "Clear",
        modifier =
            Modifier
                .size(18.dp)
                .clickable(onClick = onClick),
    )
}
