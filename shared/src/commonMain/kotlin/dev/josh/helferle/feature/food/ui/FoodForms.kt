package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.validated

/** The fields of a food, for a new one and for editing. [onSave] only gets a valid draft. */
@Composable
internal fun FoodForm(
    initial: FoodDraft?,
    initialName: String,
    saveLabel: String,
    /** Null where no photos can be read. */
    scan: LabelScanViewModel?,
    onSave: (FoodDraft) -> Unit,
    onCancel: () -> Unit,
) {
    fun text(value: Double?) = value?.let(::formatValue).orEmpty()

    var name by rememberSaveable { mutableStateOf(initial?.name ?: initialName) }
    var brand by rememberSaveable { mutableStateOf(initial?.brand.orEmpty()) }
    var unit by rememberSaveable { mutableStateOf(initial?.unit ?: FoodUnit.G) }
    var kcal by rememberSaveable { mutableStateOf(text(initial?.per100?.kcal)) }
    var protein by rememberSaveable { mutableStateOf(text(initial?.per100?.protein)) }
    var carbs by rememberSaveable { mutableStateOf(text(initial?.per100?.carbs)) }
    var fat by rememberSaveable { mutableStateOf(text(initial?.per100?.fat)) }
    var servingName by rememberSaveable { mutableStateOf(initial?.servingName.orEmpty()) }
    var servingAmount by rememberSaveable { mutableStateOf(text(initial?.servingAmount)) }

    // An empty optional field is fine; text that is not a number is not.
    fun invalid(value: String) = value.isNotBlank() && parseValue(value) == null

    // An untouched field keeps the exact stored value, which may have more decimals than are shown.
    fun valueOf(
        input: String,
        original: Double?,
    ) = if (original != null && input == text(original)) original else parseValue(input)

    val draft =
        valueOf(kcal, initial?.per100?.kcal)?.let { calories ->
            if (listOf(protein, carbs, fat, servingAmount).any(::invalid)) return@let null
            runCatching {
                FoodDraft(
                    name = name,
                    per100 =
                        FoodValues(
                            calories,
                            valueOf(protein, initial?.per100?.protein),
                            valueOf(carbs, initial?.per100?.carbs),
                            valueOf(fat, initial?.per100?.fat),
                        ),
                    unit = unit,
                    brand = brand,
                    servingName = servingName,
                    servingAmount = valueOf(servingAmount, initial?.servingAmount),
                ).validated()
            }.getOrNull()
        }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = brand,
            onValueChange = { brand = it },
            label = { Text("Brand (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        PhotoRow(
            scan = scan,
            onValues = { found ->
                // All or nothing: what this scan missed must not keep the value of the last product.
                if (!found.empty) {
                    kcal = text(found.kcal)
                    protein = text(found.protein)
                    carbs = text(found.carbs)
                    fat = text(found.fat)
                }
                found.unit?.let { unit = it }
            },
        ) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(FoodUnit.G, FoodUnit.ML).forEach {
                    FilterChip(selected = unit == it, onClick = { unit = it }, label = { Text("Per 100 ${it.label}") })
                }
            }
        }
        NumberField(kcal, { kcal = it }, "kcal", Modifier.fillMaxWidth(), isError = invalid(kcal))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(protein, { protein = it }, "Protein", Modifier.weight(1f), isError = invalid(protein))
            NumberField(carbs, { carbs = it }, "Carbs", Modifier.weight(1f), isError = invalid(carbs))
            NumberField(fat, { fat = it }, "Fat", Modifier.weight(1f), isError = invalid(fat))
        }
        Text("Portion (optional)", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = servingName,
                onValueChange = { servingName = it },
                label = { Text("Name, e.g. Slice") },
                singleLine = true,
                modifier = Modifier.weight(1.5f),
            )
            NumberField(
                servingAmount,
                { servingAmount = it },
                unit.label,
                Modifier.weight(1f),
                isError = invalid(servingAmount) || parseValue(servingAmount) == 0.0,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { draft?.let(onSave) }, enabled = draft != null) { Text(saveLabel) }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

/** Quick choices for an amount: the food's own portion and some round numbers. */
@Composable
internal fun AmountChips(
    choices: List<Pair<String, Double>>,
    onPick: (Double) -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        choices.forEach { (label, amount) ->
            FilterChip(selected = false, onClick = { onPick(amount) }, label = { Text(label) })
        }
    }
}
