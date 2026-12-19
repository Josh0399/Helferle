package dev.josh.helferle.feature.cookbook.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.core.ui.DragHandle
import dev.josh.helferle.core.ui.Lifted
import dev.josh.helferle.feature.cookbook.domain.RecipeUnit
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import helferle.shared.generated.resources.ic_close
import org.jetbrains.compose.resources.painterResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/** The form for a new recipe ([recipeId] null) or an existing one. Leaving with changes asks first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecipeEditorScreen(
    viewModel: RecipeEditorViewModel,
    recipeId: String?,
    onClose: () -> Unit,
) {
    LaunchedEffect(recipeId) { viewModel.begin(recipeId) }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val close = {
        viewModel.end()
        onClose()
    }
    val leave = { if (viewModel.changed) confirmDiscard = true else close() }

    // Newer than the navigator's handler, so it gets system back first.
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = true,
        onBackCompleted = { leave() },
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (recipeId == null) "New recipe" else "Edit recipe") },
                navigationIcon = { BackButton(leave) },
                actions = {
                    TextButton(
                        onClick = { viewModel.save(onSaved = onClose) },
                        enabled = viewModel.form != null && !viewModel.saving,
                    ) { Text("Save") }
                },
            )
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding).imePadding()) {
            val form = viewModel.form
            if (form == null) {
                CenteredBox { CircularProgressIndicator() }
            } else {
                EditorFields(form, viewModel)
            }
        }
    }

    viewModel.error?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.edit { it } },
            title = { Text("Not saved yet") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { viewModel.edit { it } }) { Text("OK") } },
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("What you changed on this recipe is not saved.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    close()
                }) { Text("Discard", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }
}

@Composable
private fun EditorFields(
    form: RecipeForm,
    viewModel: RecipeEditorViewModel,
) {
    val listState = rememberLazyListState()
    // Only ingredient rows have keys from the form, so a drag can never land on another field.
    val reorderState =
        rememberReorderableLazyListState(listState) { from, to -> viewModel.moveIngredient(from.key, to.key) }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = 48.dp),
    ) {
        item(key = "basics") {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = form.name,
                    onValueChange = { text -> viewModel.edit { it.copy(name = text) } },
                    label = { Text("Name") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField("Portions", form.servings, Modifier.weight(1f)) { text ->
                        viewModel.edit { it.copy(servings = text) }
                    }
                    NumberField("Minutes", form.minutes, Modifier.weight(1f)) { text ->
                        viewModel.edit { it.copy(minutes = text) }
                    }
                }
            }
        }
        item(key = "ingredients-title") { Heading("Ingredients") }
        items(form.ingredients, key = { it.key }) { row ->
            ReorderableItem(reorderState, key = row.key) { isDragging ->
                Lifted(isDragging) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DragHandle(row.name.ifBlank { "ingredient" }, onDragStopped = {})
                            OutlinedTextField(
                                value = row.amount,
                                onValueChange = { text -> viewModel.editRow(row.key) { it.copy(amount = text) } },
                                placeholder = { Text("–") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(76.dp),
                            )
                            UnitPicker(row.unit) { unit -> viewModel.editRow(row.key) { it.copy(unit = unit) } }
                            OutlinedTextField(
                                value = row.name,
                                onValueChange = { text ->
                                    viewModel.editRow(row.key) { it.copy(name = text) }
                                    viewModel.typed(row.key, text)
                                },
                                placeholder = { Text("Ingredient") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                                modifier =
                                    Modifier.weight(1f).onFocusChanged {
                                        if (!it.isFocused && viewModel.suggestions?.first == row.key) {
                                            viewModel.clearSuggestions()
                                        }
                                    },
                            )
                            IconButton(
                                onClick = {
                                    viewModel.edit { form -> form.copy(ingredients = form.ingredients - row) }
                                },
                            ) {
                                Icon(painterResource(Res.drawable.ic_close), contentDescription = "Remove ${row.name}")
                            }
                        }
                        viewModel.suggestions?.takeIf { it.first == row.key }?.second?.let { found ->
                            SuggestionStrip(found) { viewModel.pick(row.key, it) }
                        }
                    }
                }
            }
        }
        item(key = "add-ingredient") {
            TextButton(onClick = viewModel::addIngredient, modifier = Modifier.padding(horizontal = 8.dp)) {
                Icon(painterResource(Res.drawable.ic_add), contentDescription = null)
                Text("Add ingredient", modifier = Modifier.padding(start = 8.dp))
            }
        }
        item(key = "steps") {
            Column {
                Heading("Steps")
                OutlinedTextField(
                    value = form.steps,
                    onValueChange = { text -> viewModel.edit { it.copy(steps = text) } },
                    placeholder = { Text("One step per line") },
                    minLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                )
            }
        }
        item(key = "nutrition") {
            Column {
                Heading("Nutrition per portion (optional)")
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Calories (kcal)", form.kcal, Modifier.weight(1f)) { text ->
                            viewModel.edit { it.copy(kcal = text) }
                        }
                        NumberField("Protein (g)", form.protein, Modifier.weight(1f)) { text ->
                            viewModel.edit { it.copy(protein = text) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField("Carbs (g)", form.carbs, Modifier.weight(1f)) { text ->
                            viewModel.edit { it.copy(carbs = text) }
                        }
                        NumberField("Fat (g)", form.fat, Modifier.weight(1f)) { text ->
                            viewModel.edit { it.copy(fat = text) }
                        }
                    }
                }
            }
        }
    }
}

/** Known foods for the typed ingredient, one tap puts the name in. The nutrition per 100 g is shown with each. */
@Composable
private fun SuggestionStrip(
    found: List<IngredientSuggestion>,
    onPick: (IngredientSuggestion) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(start = 40.dp, end = 8.dp)) {
        found.forEach { suggestion ->
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable { onPick(suggestion) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(suggestion.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Text(
                    suggestion.hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun RecipeEditorViewModel.editRow(
    key: String,
    change: (IngredientRow) -> IngredientRow,
) = edit { form -> form.copy(ingredients = form.ingredients.map { if (it.key == key) change(it) else it }) }

@Composable
private fun UnitPicker(
    selected: RecipeUnit,
    onSelect: (RecipeUnit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { open = true },
            contentPadding = PaddingValues(horizontal = 4.dp),
            modifier = Modifier.width(56.dp),
        ) { Text(selected.label, maxLines = 1) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            RecipeUnit.entries.forEach { unit ->
                DropdownMenuItem(
                    text = { Text(unit.label) },
                    onClick = {
                        onSelect(unit)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, maxLines = 1) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier,
    )
}

@Composable
private fun Heading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
    )
}
