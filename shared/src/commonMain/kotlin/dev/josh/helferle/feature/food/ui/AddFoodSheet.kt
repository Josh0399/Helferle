package dev.josh.helferle.feature.food.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.feature.cookbook.domain.Recipe
import dev.josh.helferle.feature.food.catalog.BlsCatalog
import dev.josh.helferle.feature.food.catalog.BlsResource
import dev.josh.helferle.feature.food.domain.EntryDraft
import dev.josh.helferle.feature.food.domain.Food
import dev.josh.helferle.feature.food.domain.FoodDraft
import dev.josh.helferle.feature.food.domain.FoodSource
import dev.josh.helferle.feature.food.domain.FoodUnit
import dev.josh.helferle.feature.food.domain.FoodValues
import dev.josh.helferle.feature.food.domain.Meal
import dev.josh.helferle.feature.food.domain.MealTemplate
import dev.josh.helferle.feature.food.domain.SourceType
import dev.josh.helferle.feature.food.domain.templateTotal
import dev.josh.helferle.feature.food.domain.toTemplateItem
import dev.josh.helferle.feature.food.domain.validated
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource
import kotlin.math.roundToInt

private const val MAX_RESULTS = 30
private const val MAX_BASICS = 15

/** The brand of a food that came from the BLS: it shows where the values are from and marks it as a copy. */
private const val BLS_BRAND = "BLS 4.0"

/** Something that can be logged by amount: an own food or a recipe. */
private data class Pick(
    val source: FoodSource,
    val name: String,
    val unit: FoodUnit,
    /** The values of one [unit]. */
    val perUnit: FoodValues,
    val startAmount: Double,
    val choices: List<Pair<String, Double>>,
)

private fun Food.toPick(): Pick {
    val serving = draft.servingAmount
    val portion =
        serving?.let {
            "${draft.servingName ?: "Portion"} (${formatAmount(it, draft.unit)})" to it
        }
    return Pick(
        source = FoodSource(SourceType.FOOD, id),
        name = draft.name,
        unit = draft.unit,
        perUnit = draft.per100 * 0.01,
        startAmount = serving ?: 100.0,
        choices = listOfNotNull(portion) + listOf(50.0, 100.0, 200.0).map { formatAmount(it, draft.unit) to it },
    )
}

private fun Recipe.toPick(kcal: Int): Pick =
    Pick(
        source = FoodSource(SourceType.RECIPE, id),
        name = name,
        unit = FoodUnit.PORTION,
        perUnit =
            FoodValues(
                kcal.toDouble(),
                nutrition.protein?.toDouble(),
                nutrition.carbs?.toDouble(),
                nutrition.fat?.toDouble(),
            ),
        startAmount = 1.0,
        choices = listOf(0.5, 1.0, 1.5, 2.0).map { formatAmount(it, FoodUnit.PORTION) to it },
    )

private sealed interface Step {
    data object Search : Step

    data class Amount(
        val pick: Pick,
    ) : Step

    data class NewFood(
        val name: String,
        /** Set when the user scanned a barcode that no food has yet. */
        val barcode: String? = null,
    ) : Step

    data class QuickAdd(
        val name: String,
    ) : Step

    data class Template(
        val template: MealTemplate,
    ) : Step
}

/** A picked food is not saved: after a recreated activity the sheet is back at the search. */
private val StepSaver =
    listSaver<Step, Any>(
        save = {
            when (it) {
                is Step.NewFood -> listOf("new", it.name, it.barcode.orEmpty())
                is Step.QuickAdd -> listOf("quick", it.name)
                Step.Search, is Step.Amount, is Step.Template -> listOf("search")
            }
        },
        restore = {
            when (it[0]) {
                "new" -> Step.NewFood(it[1] as String, (it[2] as String).ifEmpty { null })
                "quick" -> Step.QuickAdd(it[1] as String)
                else -> Step.Search
            }
        },
    )

/** Logs one thing for [meal] on [day]: search, pick, type the amount. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddFoodSheet(
    viewModel: FoodViewModel,
    scan: LabelScanViewModel?,
    barcodeScan: BarcodeScanViewModel?,
    day: LocalDate,
    meal: Meal,
    onDismiss: () -> Unit,
) {
    var step by rememberSaveable(stateSaver = StepSaver) { mutableStateOf<Step>(Step.Search) }
    var query by rememberSaveable { mutableStateOf("") }
    var namingTemplate by rememberSaveable { mutableStateOf(false) }
    val draft by viewModel.mealDraft.collectAsStateWithLifecycle()

    // A meal that is not logged is gone when the sheet closes.
    fun close() {
        viewModel.clearDraft()
        onDismiss()
    }

    fun log(entry: EntryDraft) {
        viewModel.log(entry)
        close()
    }

    fun addToMeal(entries: List<EntryDraft>) {
        entries.forEach(viewModel::addToDraft)
        query = ""
        step = Step.Search
    }

    val bottomSpace = if (step == Step.Search) FAB_SPACE else 24.dp

    fun foodWithBarcode(code: String) = viewModel.foods.value.firstOrNull { it.draft.barcode == code }

    ModalBottomSheet(
        onDismissRequest = ::close,
        sheetState =
            rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
    ) {
        // The two buttons float over the list, so they stay in reach while a long result list scrolls.
        Box(modifier = Modifier.fillMaxWidth().imePadding()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 24.dp, end = 24.dp, bottom = bottomSpace),
            ) {
                when (val current = step) {
                    Step.Search -> {
                        SearchStep(
                            viewModel = viewModel,
                            meal = meal,
                            query = query,
                            barcodeScan = barcodeScan,
                            draft = draft,
                            onQuery = { query = it },
                            onStep = { step = it },
                            onRemoveLine = viewModel::removeFromDraft,
                            onLogAll = {
                                viewModel.logDraft()
                                close()
                            },
                            onSaveTemplate = { namingTemplate = true },
                            onDiscard = viewModel::clearDraft,
                        )
                    }

                    is Step.Amount -> {
                        val pick = current.pick

                        fun entry(amount: Double) =
                            EntryDraft(day, meal, pick.name, amount, pick.unit, pick.perUnit * amount, pick.source)
                        AmountStep(
                            viewModel = viewModel,
                            pick = pick,
                            addToMeal = draft.isNotEmpty(),
                            onBack = { step = Step.Search },
                            onAdd = { amount -> log(entry(amount)) },
                            onAddToMeal = { amount -> addToMeal(listOf(entry(amount))) },
                        )
                    }

                    is Step.Template -> {
                        TemplateStep(
                            template = current.template,
                            day = day,
                            meal = meal,
                            addToMeal = draft.isNotEmpty(),
                            onLog = { lines ->
                                if (draft.isNotEmpty()) {
                                    addToMeal(lines)
                                } else {
                                    viewModel.log(lines)
                                    close()
                                }
                            },
                            onDelete = {
                                viewModel.deleteTemplate(current.template.id)
                                step = Step.Search
                            },
                            onBack = { step = Step.Search },
                        )
                    }

                    is Step.NewFood -> {
                        var saving by remember { mutableStateOf(false) }
                        FoodForm(
                            title = "New food",
                            initial = null,
                            initialName = current.name,
                            saveLabel = "Save and choose amount",
                            scan = scan,
                            barcodeScan = barcodeScan,
                            initialBarcode = current.barcode,
                            foodWithBarcode = ::foodWithBarcode,
                            onSave = { draft ->
                                if (!saving) {
                                    saving = true
                                    viewModel.addFood(draft) { step = Step.Amount(it.toPick()) }
                                }
                            },
                            onCancel = { step = Step.Search },
                        )
                    }

                    is Step.QuickAdd -> {
                        QuickAddStep(
                            initialName = current.name,
                            scan = scan,
                            onBack = { step = Step.Search },
                            onAdd = {
                                name,
                                amount,
                                unit,
                                values,
                                ->
                                log(EntryDraft(day, meal, name, amount, unit, values))
                            },
                        )
                    }
                }
            }
            if (step == Step.Search) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.align(Alignment.BottomEnd).padding(end = 24.dp, bottom = 16.dp),
                ) {
                    ExtendedFloatingActionButton(
                        onClick = { step = Step.QuickAdd(query.trim()) },
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ) { Text("Quick add") }
                    ExtendedFloatingActionButton(onClick = { step = Step.NewFood(query.trim()) }) {
                        Icon(painterResource(Res.drawable.ic_add), contentDescription = null)
                        Text("New food", modifier = Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    }

    if (namingTemplate) {
        TemplateNameDialog(
            onSave = { name ->
                namingTemplate = false
                viewModel.saveTemplate(name, draft.map { it.toTemplateItem() })
            },
            onDismiss = { namingTemplate = false },
        )
    }
}

@Composable
private fun SearchStep(
    viewModel: FoodViewModel,
    meal: Meal,
    query: String,
    barcodeScan: BarcodeScanViewModel?,
    draft: List<EntryDraft>,
    onQuery: (String) -> Unit,
    onStep: (Step) -> Unit,
    onRemoveLine: (Int) -> Unit,
    onLogAll: () -> Unit,
    onSaveTemplate: () -> Unit,
    onDiscard: () -> Unit,
) {
    val foods by viewModel.foods.collectAsStateWithLifecycle()
    val recipes by viewModel.recipes.collectAsStateWithLifecycle()
    val templates by viewModel.templates.collectAsStateWithLifecycle()
    val wanted = query.trim()
    // A barcode of one of the user's foods needs no network: it goes straight to the amount.
    val barcode =
        rememberBarcodeButton(barcodeScan) { code ->
            val known = foods.firstOrNull { it.draft.barcode == code }
            onStep(if (known != null) Step.Amount(known.toPick()) else Step.NewFood("", code))
        }

    Text("Add to ${meal.label.lowercase()}", style = MaterialTheme.typography.titleLarge)
    if (draft.isNotEmpty()) {
        MealDraftCard(draft, onRemoveLine, onLogAll, onSaveTemplate, onDiscard)
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        placeholder = { Text("Search food or recipe") },
        trailingIcon = barcode?.let { { BarcodeIconButton(it) } },
        singleLine = true,
        shape = MaterialTheme.shapes.extraLarge,
        modifier = Modifier.fillMaxWidth(),
    )
    barcode?.message?.let {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    // The BLS file is read once; until then, and if it cannot be read, only the own foods show.
    val catalog by produceState(BlsCatalog.Empty) {
        value =
            try {
                BlsResource.catalog()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                BlsCatalog.Empty
            }
    }
    var picking by remember { mutableStateOf(false) }
    val matchingMeals = recipes.filter { it.name.contains(wanted, true) }.take(MAX_RESULTS)
    val matchingFoods =
        foods
            .filter { it.draft.name.contains(wanted, true) || it.draft.brand?.contains(wanted, true) == true }
            .take(MAX_RESULTS)
    val matchingTemplates = templates.filter { it.name.contains(wanted, true) }.take(MAX_RESULTS)
    if (matchingTemplates.isNotEmpty()) {
        SectionLabel("Saved meals")
        matchingTemplates.forEach { template ->
            ResultRow(
                title = template.name,
                detail =
                    "${template.items.size} products  ·  ${template.items.templateTotal().kcal.roundToInt()} kcal",
                onClick = { onStep(Step.Template(template)) },
            )
        }
    }
    if (matchingMeals.isNotEmpty()) {
        SectionLabel("Meals")
        matchingMeals.forEach { recipe ->
            val kcal = recipe.nutrition.kcal
            ResultRow(
                title = recipe.name,
                detail = if (kcal == null) "Add calories to this recipe to log it" else "$kcal kcal / portion",
                onClick = kcal?.let { { onStep(Step.Amount(recipe.toPick(it))) } },
            )
        }
    }
    if (matchingFoods.isNotEmpty()) {
        SectionLabel("Foods")
        matchingFoods.forEach { food ->
            val kcal =
                food.draft.per100.kcal
                    .roundToInt()
            ResultRow(
                title = food.draft.name,
                detail =
                    listOfNotNull(
                        food.draft.brand,
                        "$kcal kcal / 100 ${food.draft.unit.label}",
                    ).joinToString("  ·  "),
                onClick = { onStep(Step.Amount(food.toPick())) },
            )
        }
    }
    // A BLS food that was picked before is already one of the own foods (brand "BLS 4.0"): not listed twice.
    val basics =
        if (wanted.length < 2) {
            emptyList()
        } else {
            catalog
                .search(wanted, MAX_BASICS + foods.size)
                .filter { basic -> foods.none { it.draft.name == basic.name && it.draft.brand == BLS_BRAND } }
                .take(MAX_BASICS)
        }
    if (basics.isNotEmpty()) {
        SectionLabel("Basic foods")
        basics.forEach { basic ->
            ResultRow(
                title = basic.name,
                detail = "${basic.per100.kcal.roundToInt()} kcal / 100 g  ·  $BLS_BRAND",
                // Picking copies it into the own foods, so it works offline and keeps its values (ADR 0034).
                onClick =
                    if (picking) {
                        null
                    } else {
                        {
                            picking = true
                            viewModel.addFood(
                                FoodDraft(
                                    name = basic.name,
                                    per100 = basic.per100,
                                    unit = FoodUnit.G,
                                    brand = BLS_BRAND,
                                ),
                            ) { onStep(Step.Amount(it.toPick())) }
                        }
                    },
            )
        }
        Text(
            "Source: Max Rubner-Institut, BLS 4.0 (CC BY 4.0)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Room under the list for the floating buttons. */
private val FAB_SPACE = 88.dp

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun ResultRow(
    title: String,
    detail: String,
    onClick: (() -> Unit)?,
) {
    ListItem(
        modifier = if (onClick == null) Modifier else Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = { Text(detail) },
    ) {
        Text(title)
    }
}

@Composable
private fun AmountStep(
    viewModel: FoodViewModel,
    pick: Pick,
    /** True while a meal is being put together: Add then joins it instead of logging. */
    addToMeal: Boolean,
    onBack: () -> Unit,
    onAdd: (Double) -> Unit,
    onAddToMeal: (Double) -> Unit,
) {
    var text by remember(pick) { mutableStateOf(formatValue(pick.startAmount)) }
    var touched by remember(pick) { mutableStateOf(false) }
    LaunchedEffect(pick) {
        val last = viewModel.lastAmount(pick.source)
        if (last != null && !touched) text = formatValue(last)
    }
    val amount = parseValue(text)
    // The same rules as the use case, so the button is only active for what can be saved.
    val values = amount?.let { pick.perUnit * it }
    val valid =
        amount != null &&
            values != null &&
            runCatching {
                EntryDraft(LocalDate(2000, 1, 1), Meal.SNACK, pick.name, amount, pick.unit, values).validated()
            }.isSuccess

    Text(pick.name, style = MaterialTheme.typography.titleLarge)
    NumberField(
        value = text,
        onValueChange = {
            text = it
            touched = true
        },
        label = if (pick.unit == FoodUnit.PORTION) "Portions" else "Amount in ${pick.unit.label}",
        isError = !valid,
        modifier = Modifier.fillMaxWidth(),
    )
    AmountChips(pick.choices) {
        text = formatValue(it)
        touched = true
    }
    if (valid && values != null) {
        Text("${values.kcal.roundToInt()} kcal", style = MaterialTheme.typography.headlineSmall)
        Text(macroLine(values), style = MaterialTheme.typography.bodyMedium)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (addToMeal) {
            Button(onClick = { if (amount != null) onAddToMeal(amount) }, enabled = valid) { Text("Add to meal") }
        } else {
            Button(onClick = { if (amount != null) onAdd(amount) }, enabled = valid) { Text("Add") }
            TextButton(onClick = { if (amount != null) onAddToMeal(amount) }, enabled = valid) {
                Text("Add and pick more")
            }
        }
        TextButton(onClick = onBack) { Text("Back") }
    }
}

@Composable
private fun QuickAddStep(
    initialName: String,
    scan: LabelScanViewModel?,
    onBack: () -> Unit,
    onAdd: (String, Double, FoodUnit, FoodValues) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var kcal by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var measure by rememberSaveable { mutableStateOf(FoodUnit.G) }
    var eaten by rememberSaveable { mutableStateOf("") }

    fun invalid(value: String) = value.isNotBlank() && parseValue(value) == null

    // With an amount the values are per 100 g or ml and get multiplied; without one they are logged as typed.
    val eatenAmount = parseValue(eaten)
    val unit = if (eatenAmount != null) measure else FoodUnit.PORTION
    val amount = eatenAmount ?: 1.0
    val factor = eatenAmount?.let { it / 100 } ?: 1.0
    val values =
        parseValue(kcal)
            ?.takeIf { listOf(protein, carbs, fat, eaten).none(::invalid) }
            ?.let { FoodValues(it, parseValue(protein), parseValue(carbs), parseValue(fat)) * factor }
    val valid =
        values != null &&
            runCatching {
                EntryDraft(LocalDate(2000, 1, 1), Meal.SNACK, name, amount, unit, values).validated()
            }.isSuccess

    val labelScan =
        rememberLabelScan(scan) { found ->
            // All or nothing: what this scan missed must not keep the value of the last product.
            if (!found.empty) {
                kcal = found.kcal?.let(::formatValue).orEmpty()
                protein = found.protein?.let(::formatValue).orEmpty()
                carbs = found.carbs?.let(::formatValue).orEmpty()
                fat = found.fat?.let(::formatValue).orEmpty()
            }
            found.unit?.let { measure = it }
        }

    Text("Quick add", style = MaterialTheme.typography.titleLarge)
    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("What did you eat?") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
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
    Text("Amount (optional)", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(FoodUnit.G, FoodUnit.ML).forEach {
            FilterChip(selected = measure == it, onClick = { measure = it }, label = { Text(it.label) })
        }
    }
    NumberField(
        eaten,
        { eaten = it },
        "Amount in ${measure.label}",
        Modifier.fillMaxWidth(),
        isError = invalid(eaten) || eatenAmount == 0.0,
    )
    Text(
        text =
            "With an amount, the values above count per 100 ${measure.label}. " +
                "Without one, they are logged as typed.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (valid && values != null && eatenAmount != null) {
        Text("${values.kcal.roundToInt()} kcal", style = MaterialTheme.typography.headlineSmall)
        Text(macroLine(values), style = MaterialTheme.typography.bodyMedium)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { values?.let { onAdd(name, amount, unit, it) } }, enabled = valid) { Text("Add") }
        TextButton(onClick = onBack) { Text("Back") }
    }
}
