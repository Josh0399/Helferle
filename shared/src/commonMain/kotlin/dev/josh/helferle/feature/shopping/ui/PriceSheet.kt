package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.price.EstimateSource
import dev.josh.helferle.feature.shopping.price.PriceBook
import dev.josh.helferle.feature.shopping.price.PriceEstimate
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.price.ProductChoice
import dev.josh.helferle.feature.shopping.price.basisOf
import dev.josh.helferle.feature.shopping.price.formatCents
import dev.josh.helferle.feature.shopping.price.parseCents
import dev.josh.helferle.feature.shopping.price.productChoices

/**
 * Bottom sheet for the price of one item (ADR 0024). The user can leave it automatic (the usual product),
 * pick a product from the history, type a price for this item, or remember the price of a product.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PriceSheet(
    item: ShoppingItem,
    estimate: PriceEstimate?,
    book: PriceBook,
    shops: List<Shop>,
    onAutomatic: () -> Unit,
    onChoose: (productId: String) -> Unit,
    onTypePrice: (cents: Int) -> Unit,
    onRemember: (productName: String, group: String, cents: Int, unit: PriceUnit) -> Unit,
    onDismiss: () -> Unit,
) {
    // Two steps: the automatic price, or "Manual…" with the history, a typed price and remembering a price.
    var manual by remember { mutableStateOf(false) }
    val choices = remember(item, book) { productChoices(item, book) }
    val shopNames = remember(shops) { shops.associate { it.id to it.name } }
    // Prices are per piece, kg or litre. Items in g or ml count as kg or litres, so the user never converts.
    val basis = remember(item.unit) { basisOf(item).first }
    val groups =
        remember(book) {
            book.products
                .filter { it.deletedAt == null }
                .groupingBy { it.group }
                .eachCount()
                .entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
                .map { it.key }
        }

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
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 24.dp),
        ) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            Text(
                text = estimateSummary(estimate),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )

            val automatic = item.productId == null && item.customPriceCents == null
            if (!manual) {
                ChoiceRow(
                    title = "Automatic",
                    subtitle = "The product you buy most often",
                    selected = automatic,
                    onClick = {
                        onAutomatic()
                        onDismiss()
                    },
                )
                ChoiceRow(
                    title = "Manual…",
                    subtitle = manualSubtitle(item, choices),
                    selected = !automatic,
                    onClick = { manual = true },
                )
            } else {
                TextButton(onClick = { manual = false }, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text("‹ Back")
                }
                choices.forEach { choice ->
                    ChoiceRow(
                        title = choice.product.name,
                        subtitle = historyText(choice, shopNames),
                        selected = item.customPriceCents == null && item.productId == choice.product.id,
                        onClick = {
                            onChoose(choice.product.id)
                            onDismiss()
                        },
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                TypePrice(
                    basis = basis,
                    initialCents = item.customPriceCents,
                    onSave = {
                        onTypePrice(it)
                        onDismiss()
                    },
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                RememberPrice(
                    initialName = item.name,
                    initialGroup =
                        choices
                            .firstOrNull()
                            ?.product
                            ?.group
                            .orEmpty(),
                    groups = groups,
                    basis = basis,
                    onSave = { name, group, cents, unit ->
                        onRemember(name, group, cents, unit)
                        onDismiss()
                    },
                )
            }
        }
    }
}

@Composable
private fun ChoiceRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(subtitle) },
    )
}

@Composable
private fun TypePrice(
    basis: PriceUnit,
    initialCents: Int?,
    onSave: (Int) -> Unit,
) {
    var text by remember { mutableStateOf(initialCents?.let { centsToText(it) }.orEmpty()) }
    val cents = parseCents(text)
    Column(
        modifier = Modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Type a price", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("Price in € per ${basis.label}") },
            singleLine = true,
            isError = text.isNotBlank() && cents == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { cents?.let(onSave) }, enabled = cents != null) { Text("Use this price") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RememberPrice(
    initialName: String,
    initialGroup: String,
    groups: List<String>,
    basis: PriceUnit,
    onSave: (name: String, group: String, cents: Int, unit: PriceUnit) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var group by remember { mutableStateOf(initialGroup) }
    var priceText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(basis) }
    val cents = parseCents(priceText)
    Column(
        modifier = Modifier.padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("Remember a price", style = MaterialTheme.typography.titleMedium)
        Text(
            "Saves what it cost at this shop today and uses it for this item. " +
                "Similar names find each other, so \"Tomate\" and \"Tomaten\" share their prices.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Product") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = priceText,
            onValueChange = { priceText = it },
            label = { Text("Price in €") },
            singleLine = true,
            isError = priceText.isNotBlank() && cents == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PriceUnit.entries.forEach { option ->
                FilterChip(
                    selected = option == unit,
                    onClick = { unit = option },
                    label = { Text("per ${option.label}") },
                )
            }
        }
        OutlinedTextField(
            value = group,
            onValueChange = { group = it },
            label = { Text("Group (optional)") },
            supportingText = { Text("Only needed when names differ, for example all milks under \"Milch\".") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        GroupSuggestions(groups = groups, typed = group, onPick = { group = it })
        Button(
            onClick = { cents?.let { onSave(name, group, it, unit) } },
            enabled = cents != null && name.isNotBlank(),
        ) {
            Text("Save price")
        }
    }
}

private fun estimateSummary(estimate: PriceEstimate?): String =
    when {
        estimate == null -> "No price known yet."

        estimate.source == EstimateSource.TYPED -> "Your price: ${formatCents(
            estimate.unitCents,
        )} per ${estimate.priceUnit.label}"

        else -> "About ${formatCents(
            estimate.unitCents,
        )} (${estimate.productName}${if (estimate.otherShop) ", other shop" else ""})"
    }

/** What the "Manual…" row says: the pinned product or the typed price, or what can be done there. */
private fun manualSubtitle(
    item: ShoppingItem,
    choices: List<ProductChoice>,
): String =
    when {
        item.customPriceCents != null -> "Your price: ${formatCents(item.customPriceCents)}"
        item.productId != null -> choices.firstOrNull { it.product.id == item.productId }?.product?.name ?: "A product"
        else -> "Pick a product, type a price or remember one"
    }

/** "1,35 € · Lidl · 2026-12-14 (4 prices)", newest price first. */
private fun historyText(
    choice: ProductChoice,
    shopNames: Map<String, String>,
): String {
    val latest = choice.latest ?: return "No price yet"
    val shop = latest.shopId?.let { shopNames[it] }
    val count = choice.prices.size
    return listOfNotNull(
        "${formatCents(latest.amountCents)} per ${latest.unit.label}",
        shop,
        latest.boughtOn.toString(),
        if (count > 1) "$count prices" else null,
    ).joinToString(" · ")
}

private fun centsToText(cents: Int): String = "${cents / 100},${(cents % 100).toString().padStart(2, '0')}"

private const val MAX_GROUP_CHIPS = 6

/**
 * Quick picks for the group. Empty field: the most used groups. While typing: only groups that contain the
 * text. Never more than [MAX_GROUP_CHIPS], in one row that scrolls sideways, so many groups cannot crowd the sheet.
 * [groups] is sorted by use, most used first.
 */
@Composable
private fun GroupSuggestions(
    groups: List<String>,
    typed: String,
    onPick: (String) -> Unit,
) {
    val text = typed.trim()
    val shown =
        groups
            .filter { text.isEmpty() || (it.contains(text, ignoreCase = true) && !it.equals(text, ignoreCase = true)) }
            .take(MAX_GROUP_CHIPS)
    if (shown.isEmpty()) return
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        shown.forEach { existing ->
            FilterChip(selected = false, onClick = { onPick(existing) }, label = { Text(existing) })
        }
    }
}
