package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.food.barcode.Lookup
import dev.josh.helferle.feature.food.barcode.ScannedProduct
import dev.josh.helferle.feature.food.barcode.describe
import dev.josh.helferle.feature.food.domain.Food
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.validated

/** The fields of a food, for a new one and for editing. [onSave] only gets a valid draft. */
@Composable
internal fun FoodForm(
    /** Shown at the top, with the barcode button on its right. */
    title: String,
    initial: FoodDraft?,
    initialName: String,
    saveLabel: String,
    /** Null where no photos can be read. */
    scan: LabelScanViewModel?,
    barcodeScan: BarcodeScanViewModel?,
    /** A barcode that was just scanned for a food that is not in the database yet: it is looked up at once. */
    initialBarcode: String?,
    foodWithBarcode: (String) -> Food?,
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
    var barcode by rememberSaveable { mutableStateOf(initial?.barcode ?: initialBarcode.orEmpty()) }
    // The code being looked up, the code waiting for the user's consent, and what the lookup said.
    var lookingUp by rememberSaveable { mutableStateOf<String?>(null) }
    var askToLookUp by rememberSaveable { mutableStateOf<String?>(null) }
    var note by rememberSaveable { mutableStateOf<String?>(null) }
    var fromOnline by rememberSaveable { mutableStateOf(false) }
    var started by rememberSaveable { mutableStateOf(false) }

    fun startLookup(code: String) {
        barcode = code
        val known = foodWithBarcode(code)
        when {
            known != null && code != initial?.barcode -> {
                note = "You already have \"${known.draft.name}\" with this barcode."
            }

            barcodeScan == null -> {
                Unit
            }

            barcodeScan.lookupOn -> {
                note = null
                lookingUp = code
            }

            else -> {
                askToLookUp = code
            }
        }
    }

    fun fill(product: ScannedProduct) {
        if (name.isBlank()) product.name?.let { name = it }
        if (brand.isBlank()) product.brand?.let { brand = it }
        // All or nothing, like a label: what the product lacks must not keep the value of another one.
        if (!product.values.empty) {
            kcal = text(product.values.kcal)
            protein = text(product.values.protein)
            carbs = text(product.values.carbs)
            fat = text(product.values.fat)
        }
        product.values.unit?.let { unit = it }
        if (servingAmount.isBlank()) {
            product.servingAmount?.let {
                servingAmount = formatValue(it)
                if (servingName.isBlank()) servingName = "Serving"
            }
        }
        fromOnline = true
        note = describe(product)
    }

    val barcodeButton = rememberBarcodeButton(barcodeScan, ::startLookup)
    LaunchedEffect(Unit) {
        if (!started) {
            started = true
            initialBarcode?.let(::startLookup)
        }
    }
    LaunchedEffect(lookingUp) {
        val code = lookingUp ?: return@LaunchedEffect
        when (val result = barcodeScan?.find(code)) {
            is Lookup.Found -> fill(result.product)
            Lookup.NotFound -> note = "This barcode is not in Open Food Facts. Type the values or scan the label."
            Lookup.Failed -> note = "Open Food Facts could not be reached. Try again later."
            null -> Unit
        }
        lookingUp = null
    }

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
                    barcode = barcode.ifBlank { null },
                ).validated()
            }.getOrNull()
        }

    val labelScan =
        rememberLabelScan(scan) { found ->
            // All or nothing: what this scan missed must not keep the value of the last product.
            if (!found.empty) {
                kcal = text(found.kcal)
                protein = text(found.protein)
                carbs = text(found.carbs)
                fat = text(found.fat)
            }
            found.unit?.let { unit = it }
        }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            barcodeButton?.let { BarcodeIconButton(it) }
        }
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
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(FoodUnit.G, FoodUnit.ML).forEach {
                FilterChip(selected = unit == it, onClick = { unit = it }, label = { Text("Per 100 ${it.label}") })
            }
        }
        if (lookingUp != null) Text("Looking up the product…", style = MaterialTheme.typography.bodySmall)
        (note ?: barcodeButton?.message)?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (barcode.isNotBlank()) {
            val links = LocalUriHandler.current
            val colors = MaterialTheme.colorScheme
            Text(
                text = if (fromOnline) "Barcode $barcode · Data: Open Food Facts" else "Barcode $barcode",
                style = MaterialTheme.typography.bodySmall,
                color = if (fromOnline) colors.primary else colors.onSurfaceVariant,
                modifier =
                    if (fromOnline) {
                        Modifier.clickable { links.openUri("https://world.openfoodfacts.org/product/$barcode") }
                    } else {
                        Modifier
                    },
            )
        }
        NutritionFields(
            kcal = kcal,
            protein = protein,
            carbs = carbs,
            fat = fat,
            onKcal = { kcal = it },
            onProtein = { protein = it },
            onCarbs = { carbs = it },
            onFat = { fat = it },
            invalid = ::invalid,
            scan = labelScan,
        )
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

    askToLookUp?.let { code ->
        BarcodeLookupDialog(
            onTurnOn = {
                barcodeScan?.allowLookup()
                askToLookUp = null
                lookingUp = code
            },
            onDismiss = { askToLookUp = null },
        )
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
