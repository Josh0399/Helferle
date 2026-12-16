package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.price.formatCents
import dev.josh.helferle.feature.shopping.price.parseCents
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.ReceiptReview
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner
import dev.josh.helferle.feature.shopping.receipt.ReviewLine
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_close
import org.jetbrains.compose.resources.painterResource

/**
 * Import prices from a receipt screenshot. The text is read on the device. Nothing is saved before the user has
 * seen every line and pressed Save (ADR 0025).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptImportScreen(
    viewModel: ReceiptImportViewModel,
    scanner: ReceiptScanner,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val shops by viewModel.shops.collectAsStateWithLifecycle()
    val analyzeWithAi by viewModel.analyzeWithAi.collectAsStateWithLifecycle()
    val pick = scanner.rememberPicker(viewModel::filesPicked)
    val takePhoto = scanner.rememberCamera { photo -> photo?.let { viewModel.filesPicked(listOf(it)) } }

    // The picture shown fullscreen, and whether "Discard this import?" is being asked.
    var openImage by remember { mutableStateOf<String?>(null) }
    var confirmCancel by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            val current = state
            val image = (current as? ReceiptImportState.Review)?.review?.image
            TopAppBar(
                title = { Text("Import receipt") },
                navigationIcon = { BackButton(onBack) },
                expandedHeight = if (image != null) 104.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                actions = {
                    if (image != null) {
                        ReceiptThumbnail(
                            image = image,
                            scanner = scanner,
                            onOpen = { openImage = it },
                            modifier = Modifier.padding(end = 16.dp).size(width = 64.dp, height = 88.dp),
                        )
                    }
                    // A single review has its Cancel next to Save.
                    val cancel: (() -> Unit)? =
                        when (current) {
                            is ReceiptImportState.Batch, is ReceiptImportState.Choose -> {
                                ({ confirmCancel = true })
                            }

                            is ReceiptImportState.Reading -> {
                                if (current.total > 1) ({ confirmCancel = true }) else viewModel::cancel
                            }

                            else -> {
                                null
                            }
                        }
                    if (cancel != null) {
                        IconButton(onClick = cancel) {
                            Icon(painterResource(Res.drawable.ic_close), contentDescription = "Cancel import")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (val current = state) {
                ReceiptImportState.Idle -> {
                    Intro(
                        aiAvailable = viewModel.aiAvailable,
                        analyzeWithAi = analyzeWithAi,
                        onAnalyzeWithAi = viewModel::setAnalyzeWithAi,
                        onPick = pick,
                        onPhoto = takePhoto,
                    )
                }

                is ReceiptImportState.Reading -> {
                    CenteredBox {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Text(
                                when {
                                    !current.ai -> {
                                        "Reading receipt ${minOf(current.done + 1, current.total)} of ${current.total}"
                                    }

                                    current.total == 1 -> {
                                        "AI is reading the receipt"
                                    }

                                    else -> {
                                        "AI is reading ${current.total} receipts, ${current.done} done"
                                    }
                                },
                                modifier = Modifier.padding(top = 16.dp),
                            )
                        }
                    }
                }

                ReceiptImportState.Saving -> {
                    CenteredBox { CircularProgressIndicator() }
                }

                is ReceiptImportState.Choose -> {
                    ChooseReviewContent(
                        count = current.count,
                        onTogether = viewModel::reviewTogether,
                        onOneByOne = viewModel::reviewOneByOne,
                    )
                }

                is ReceiptImportState.Batch -> {
                    BatchReviewContent(
                        state = current,
                        shops = shops,
                        scanner = scanner,
                        onOpenImage = { openImage = it },
                        onIncluded = viewModel::setIncluded,
                        onShop = viewModel::setBatchShop,
                        onProposedShop = viewModel::useProposedBatchShop,
                        onMove = viewModel::moveBatchLine,
                        onEdit = viewModel::editBatchLine,
                        onSave = viewModel::saveBatch,
                    )
                }

                is ReceiptImportState.Review -> {
                    ReviewContent(
                        review = current.review,
                        position = current.position,
                        count = current.count,
                        skippable = current.skippable,
                        error = current.error,
                        sorting = current.sorting,
                        aiNote = current.aiNote,
                        shops = shops,
                        onShop = viewModel::setShop,
                        onProposedShop = viewModel::useProposedShop,
                        onMove = viewModel::moveLine,
                        onEdit = viewModel::editLine,
                        onSave = viewModel::save,
                        onSkip = viewModel::skip,
                        onCancel = { confirmCancel = true },
                    )
                }

                is ReceiptImportState.Done -> {
                    Message(text = summaryText(current.summary), action = "Import more", onAction = viewModel::reset)
                }

                is ReceiptImportState.Failed -> {
                    Message(text = current.message, action = "Try again", onAction = viewModel::reset)
                }
            }
        }
    }

    openImage?.let { image ->
        ReceiptImageDialog(image = image, scanner = scanner, onDismiss = { openImage = null })
    }
    if (confirmCancel) {
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text("Discard this import?") },
            text = {
                Text(
                    when (state) {
                        is ReceiptImportState.Reading -> "The receipts read so far are lost."
                        is ReceiptImportState.Choose -> "The receipts that were read are lost."
                        else -> "Receipts that are not saved yet and your changes to them are lost."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmCancel = false
                        viewModel.cancel()
                    },
                ) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancel = false }) {
                    val reviewing = state is ReceiptImportState.Review || state is ReceiptImportState.Batch
                    Text(if (reviewing) "Keep reviewing" else "Continue")
                }
            },
        )
    }
}

@Composable
private fun Intro(
    aiAvailable: Boolean,
    analyzeWithAi: Boolean,
    onAnalyzeWithAi: (Boolean) -> Unit,
    onPick: () -> Unit,
    onPhoto: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Learn prices from receipts", style = MaterialTheme.typography.titleLarge)
        Text(
            "Pick one or more screenshots of Lidl Plus receipts, or take a photo of a paper receipt. " +
                "Nothing is saved before you confirm it.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Analyze with AI", style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        !aiAvailable -> {
                            "Turn on AI and add your API key in Settings to use this."
                        }

                        analyzeWithAi -> {
                            "The whole picture is sent to Anthropic with your API key, including anything else " +
                                "printed on it, such as card or loyalty numbers."
                        }

                        else -> {
                            "Off: the text is read on this phone and the pictures are not sent anywhere."
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = analyzeWithAi, onCheckedChange = onAnalyzeWithAi, enabled = aiAvailable)
        }
        Button(onClick = onPick) { Text("Choose images") }
        OutlinedButton(onClick = onPhoto) { Text("Take photo") }
    }
}

@Composable
private fun Message(
    text: String,
    action: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(onClick = onAction) { Text(action) }
    }
}

@Composable
private fun ReviewContent(
    review: ReceiptReview,
    position: Int,
    count: Int,
    skippable: Boolean,
    error: String?,
    sorting: Boolean,
    aiNote: String?,
    shops: List<Shop>,
    onShop: (String?) -> Unit,
    onProposedShop: () -> Unit,
    onMove: (Int, LineBucket) -> Unit,
    onEdit: (index: Int, name: String, unitCents: Int, unit: PriceUnit, group: String, packSize: PackSize?) -> Unit,
    onSave: () -> Unit,
    onSkip: () -> Unit,
    onCancel: () -> Unit,
) {
    var editing by remember { mutableStateOf<Int?>(null) }
    var open by remember { mutableStateOf(setOf(LineBucket.KEEP, LineBucket.TIDY)) }
    val saveCount = review.priceRows().size

    Column(modifier = Modifier.fillMaxSize()) {
        if (count > 1) {
            Text(
                "Receipt $position of $count",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
        CheckBanner(review)
        review.readNote?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        }
        ShopChips(
            shops = shops,
            selectedId = review.shopId,
            proposed = review.proposedShop?.name,
            proposedSelected = review.createProposed,
            onSelect = onShop,
            onSelectProposed = onProposedShop,
        )
        if (sorting) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Sorting the lines…", style = MaterialTheme.typography.bodySmall)
            }
        }
        aiNote?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
            LineBucket.entries.forEach { bucket ->
                val inBucket = review.lines.withIndex().filter { it.value.bucket == bucket }
                // An empty "tidy" or "drop" section is not worth a header; "save as printed" always shows.
                if (inBucket.isEmpty() && bucket != LineBucket.KEEP) return@forEach
                item(key = "header-$bucket") {
                    SectionHeader(
                        title = "${bucketTitle(bucket)} (${inBucket.size})",
                        expanded = bucket in open,
                        onToggle = { open = if (bucket in open) open - bucket else open + bucket },
                    )
                }
                if (bucket in open) {
                    items(inBucket, key = { "line-${it.index}" }) { (index, line) ->
                        LineRow(
                            line = line,
                            price = "${formatCents(line.unitCents)} per ${line.unit.label}",
                            onMove = { onMove(index, it) },
                            onClick = { editing = index },
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
            if (skippable) OutlinedButton(onClick = onSkip) { Text("Skip") }
            Button(onClick = onSave, enabled = saveCount > 0 && !sorting, modifier = Modifier.weight(1f)) {
                Text(if (saveCount == 1) "Save 1 price" else "Save $saveCount prices")
            }
        }
    }

    editing?.let { index ->
        review.lines.getOrNull(index)?.let { line ->
            EditLineDialog(
                line = line,
                onSave = { name, cents, group, pack ->
                    onEdit(index, name, cents, line.unit, group, pack)
                    editing = null
                },
                onDismiss = { editing = null },
            )
        }
    }
}

internal fun bucketTitle(bucket: LineBucket): String =
    when (bucket) {
        LineBucket.KEEP -> "Save as printed"
        LineBucket.TIDY -> "Tidied"
        LineBucket.DROP -> "Don't save"
    }

@Composable
internal fun SectionHeader(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Text(if (expanded) "Hide" else "Show", style = MaterialTheme.typography.labelMedium)
    }
}

/** Says whether the lines add up to the printed total, and how far off they are if not. */
@Composable
private fun CheckBanner(review: ReceiptReview) {
    val colors = MaterialTheme.colorScheme
    val (text, color) =
        when {
            !review.totalFound -> {
                "The total was not found, so the lines cannot be checked. Look at each price." to colors.error
            }

            review.balanced -> {
                "All lines add up to ${formatCents(review.totalCents)}." to colors.primary
            }

            else -> {
                "The lines are ${formatCents(kotlin.math.abs(review.difference))} " +
                    (if (review.difference > 0) "below" else "above") +
                    " the total of ${formatCents(review.totalCents)}. A line may be missing or misread." to colors.error
            }
        }
    Text(
        text = text + if (review.dateFound) "" else " The date was not found, today is used.",
        style = MaterialTheme.typography.bodyMedium,
        color = color,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun ShopChips(
    shops: List<Shop>,
    selectedId: String?,
    proposed: String?,
    proposedSelected: Boolean,
    onSelect: (String?) -> Unit,
    onSelectProposed: () -> Unit,
) {
    val choices =
        buildList {
            add(ShopChoice("No shop", selectedId == null && !proposedSelected) { onSelect(null) })
            if (proposed != null) add(ShopChoice("New: $proposed", proposedSelected, onSelectProposed))
            shops.forEach { shop -> add(ShopChoice(shop.label, shop.id == selectedId) { onSelect(shop.id) }) }
        }
    val scroll = rememberScrollState()
    val selectedLabel = choices.firstOrNull { it.selected }?.label
    // The chosen chip moves to the front, so the row goes back to the start to show it.
    LaunchedEffect(selectedLabel) { scroll.scrollTo(0) }
    Row(
        modifier = Modifier.horizontalScroll(scroll).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // sortedBy is stable: everything that is not chosen keeps its usual order.
        choices.sortedBy { !it.selected }.forEach { choice ->
            FilterChip(
                selected = choice.selected,
                onClick = choice.onClick,
                label = { Text(choice.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

private class ShopChoice(
    val label: String,
    val selected: Boolean,
    val onClick: () -> Unit,
)

@Composable
internal fun LineRow(
    line: ReviewLine,
    price: String,
    onMove: (LineBucket) -> Unit,
    onClick: () -> Unit,
) {
    val tidy = line.tidy.takeIf { line.bucket == LineBucket.TIDY }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
        headlineContent = { Text(tidy?.name ?: line.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val detail =
                listOfNotNull(
                    "remembered".takeIf { line.remembered },
                    tidy?.let { "was: ${line.printed}" },
                    tidy?.group?.takeIf { it.isNotBlank() }?.let { "group $it" },
                    tidy?.packSize?.let { "${formatAmount(it.amount)} ${it.unit.code}" },
                ).joinToString(" · ").ifEmpty { null }
            if (detail != null) Text(detail, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
        trailingContent = {
            Column(horizontalAlignment = Alignment.End) {
                Text(price)
                Row {
                    LineBucket.entries.filter { it != line.bucket }.forEach { target ->
                        TextButton(onClick = { onMove(target) }) {
                            Text(
                                when (target) {
                                    LineBucket.KEEP -> "As printed"
                                    LineBucket.TIDY -> "Tidy"
                                    LineBucket.DROP -> "Drop"
                                },
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }
        },
    )
}

@Composable
internal fun EditLineDialog(
    line: ReviewLine,
    priceEditable: Boolean = true,
    onSave: (name: String, cents: Int, group: String, packSize: PackSize?) -> Unit,
    onDismiss: () -> Unit,
) {
    val tidy = line.tidy.takeIf { line.bucket == LineBucket.TIDY }
    var name by remember { mutableStateOf(tidy?.name ?: line.name) }
    var priceText by remember { mutableStateOf(centsText(line.unitCents)) }
    var group by remember { mutableStateOf(tidy?.group.orEmpty()) }
    var packText by remember { mutableStateOf(tidy?.packSize?.let { formatAmount(it.amount) }.orEmpty()) }
    var packUnit by remember { mutableStateOf(tidy?.packSize?.unit ?: PackUnit.G) }
    val pack = PackSize.of(packText.trim().replace(',', '.').toDoubleOrNull(), packUnit)
    val cents = parseCents(priceText)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fix line") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (priceEditable) {
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text("Price in € per ${line.unit.label}") },
                        singleLine = true,
                        isError = cents == null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (tidy != null) {
                    OutlinedTextField(
                        value = group,
                        onValueChange = { group = it },
                        label = { Text("Group") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = packText,
                            onValueChange = { packText = it },
                            label = { Text("Pack size (optional)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        PackUnit.entries.forEach { option ->
                            FilterChip(
                                selected = option == packUnit,
                                onClick = { packUnit = option },
                                label = { Text(option.code) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { cents?.let { onSave(name, it, group, pack) } },
                enabled = cents != null && name.isNotBlank(),
            ) {
                Text("Done")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** "1,35" from cents, for a text field. */
private fun centsText(cents: Int): String = "${cents / 100},${(cents % 100).toString().padStart(2, '0')}"

/** The end of an import: what was saved and what was not. */
private fun summaryText(summary: ImportSummary): String =
    buildList {
        add("Saved ${summary.prices} prices from ${summary.saved} receipts.")
        if (summary.duplicates > 0) add("${summary.duplicates} already imported.")
        if (summary.skipped > 0) add("${summary.skipped} skipped.")
        if (summary.unreadable > 0) add("${summary.unreadable} could not be read.")
    }.joinToString(" ")
