package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.PackUnit
import dev.josh.helferle.feature.shopping.price.ProductRow
import dev.josh.helferle.feature.shopping.price.formatCents
import kotlinx.coroutines.launch

/**
 * Everything the price book knows, as groups of products. Filter by shop, edit a product (name, group, pack size)
 * or delete it (a soft delete with undo).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductsScreen(
    viewModel: ProductsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<ProductRow?>(null) }
    var collapsed by remember { mutableStateOf(emptySet<String>()) }

    // Long press selects. While something is selected a tap toggles instead of editing.
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val visibleIds = remember(state.groups) { state.groups.flatMap { g -> g.products.map { it.product.id } } }
    // A product that vanished (deleted, or filtered out by the shop chips) cannot stay selected.
    val chosen = selected.filter { it in visibleIds }.toSet()

    Scaffold(
        topBar = {
            if (chosen.isEmpty()) {
                TopAppBar(title = { Text("Products") }, navigationIcon = { BackButton(onBack) })
            } else {
                TopAppBar(
                    title = { Text("${chosen.size} selected") },
                    navigationIcon = { TextButton(onClick = { selected = emptySet() }) { Text("Cancel") } },
                    actions = {
                        if (chosen.size < visibleIds.size) {
                            TextButton(onClick = { selected = visibleIds.toSet() }) { Text("All") }
                        }
                        TextButton(
                            onClick = {
                                val ids = chosen.toList()
                                selected = emptySet()
                                viewModel.deleteAll(ids)
                                scope.launch {
                                    val result =
                                        snackbarHostState.showSnackbar(
                                            message =
                                                if (ids.size ==
                                                    1
                                                ) {
                                                    "Deleted 1 product"
                                                } else {
                                                    "Deleted ${ids.size} products"
                                                },
                                            actionLabel = "Undo",
                                            duration = SnackbarDuration.Long,
                                        )
                                    if (result == SnackbarResult.ActionPerformed) viewModel.restoreAll(ids)
                                }
                            },
                        ) {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            ShopFilter(state.shops, state.shopId, viewModel::showShop)
            when {
                state.loading -> {
                    Unit
                }

                state.groups.isEmpty() -> {
                    CenteredBox {
                        Text(
                            if (state.shopId == null) {
                                "No products yet. Import a receipt or remember a price."
                            } else {
                                "Nothing was bought at this shop yet."
                            },
                            modifier = Modifier.padding(24.dp),
                        )
                    }
                }

                else -> {
                    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                        state.groups.forEach { group ->
                            val key = group.name.lowercase()
                            item(key = "group-$key") {
                                GroupHeader(group.name, group.products.size, key !in collapsed) {
                                    collapsed = if (key in collapsed) collapsed - key else collapsed + key
                                }
                            }
                            if (key !in collapsed) {
                                items(group.products, key = { it.product.id }) { row ->
                                    val id = row.product.id
                                    val toggle = { selected = if (id in chosen) chosen - id else chosen + id }
                                    ProductListItem(
                                        row = row,
                                        shops = state.shops,
                                        selecting = chosen.isNotEmpty(),
                                        isSelected = id in chosen,
                                        onClick = { if (chosen.isEmpty()) editing = row else toggle() },
                                        onLongClick = toggle,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editing?.let { row ->
        EditProductDialog(
            row = row,
            error = state.error,
            onSave = { name, group, pack ->
                viewModel.update(row.product.id, name, group, pack)
                editing = null
            },
            onDelete = {
                editing = null
                viewModel.delete(row.product.id)
                scope.launch {
                    val result =
                        snackbarHostState.showSnackbar(
                            message = "Deleted \"${row.product.name}\"",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Long,
                        )
                    if (result == SnackbarResult.ActionPerformed) viewModel.restore(row.product.id)
                }
            },
            onDismiss = {
                editing = null
                viewModel.dismissError()
            },
        )
    }
}

@Composable
private fun ShopFilter(
    shops: List<Shop>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(selected = selected == null, onClick = { onSelect(null) }, label = { Text("All shops") })
        shops.forEach { shop ->
            FilterChip(
                selected = shop.id == selected,
                onClick = { onSelect(shop.id) },
                label = { Text(shop.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
private fun GroupHeader(
    name: String,
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            "$name ($count)",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Text(if (expanded) "Hide" else "Show", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun ProductListItem(
    row: ProductRow,
    shops: List<Shop>,
    selecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val shopNames = remember(shops) { shops.associate { it.id to it.name } }
    val latest = row.latest
    ListItem(
        modifier = Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors =
            ListItemDefaults.colors(
                containerColor =
                    if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
            ),
        leadingContent = if (selecting) ({ Checkbox(checked = isSelected, onCheckedChange = { onClick() }) }) else null,
        headlineContent = { Text(row.product.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            val detail =
                listOfNotNull(
                    latest?.let { "${formatCents(it.amountCents)} per ${it.unit.label}" },
                    latest?.shopId?.let { shopNames[it] },
                    row.product.packSize?.let { "${formatAmount(it.amount)} ${it.unit.code}" },
                    if (row.prices.size > 1) "${row.prices.size} prices" else null,
                ).joinToString(" · ")
            Text(detail.ifEmpty { "No price yet" }, maxLines = 2, overflow = TextOverflow.Ellipsis)
        },
    )
}

@Composable
private fun EditProductDialog(
    row: ProductRow,
    error: String?,
    onSave: (name: String, group: String, packSize: PackSize?) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val product = row.product
    var name by remember { mutableStateOf(product.name) }
    var group by remember { mutableStateOf(if (product.group == product.name) "" else product.group) }
    var packText by remember { mutableStateOf(product.packSize?.let { formatAmount(it.amount) }.orEmpty()) }
    var packUnit by remember { mutableStateOf(product.packSize?.unit ?: PackUnit.G) }
    val amount = packText.trim().replace(',', '.').toDoubleOrNull()
    val pack = PackSize.of(amount, packUnit)
    // A filled field that is no valid pack size is an error; an empty one means "no pack size".
    val packInvalid = packText.isNotBlank() && pack == null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit product") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Product") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = group,
                    onValueChange = { group = it },
                    label = { Text("Group (empty: its own group)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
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
                        isError = packInvalid,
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
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, group, pack) },
                enabled = name.isNotBlank() && !packInvalid,
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
