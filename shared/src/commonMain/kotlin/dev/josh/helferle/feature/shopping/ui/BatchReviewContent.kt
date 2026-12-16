package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.price.PackSize
import dev.josh.helferle.feature.shopping.price.formatCents
import dev.josh.helferle.feature.shopping.receipt.BatchLine
import dev.josh.helferle.feature.shopping.receipt.BatchReceipt
import dev.josh.helferle.feature.shopping.receipt.LineBucket
import dev.josh.helferle.feature.shopping.receipt.LineKey
import dev.josh.helferle.feature.shopping.receipt.ReceiptReview
import dev.josh.helferle.feature.shopping.receipt.ReceiptScanner

/** Asked once several receipts have been read. */
@Composable
internal fun ChooseReviewContent(
    count: Int,
    onTogether: () -> Unit,
    onOneByOne: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("$count receipts read", style = MaterialTheme.typography.titleLarge)
        Text(
            "Review them together to see every product once and confirm it for all receipts. Or go through them " +
                "one by one.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Button(onClick = onTogether) { Text("Review together") }
        OutlinedButton(onClick = onOneByOne) { Text("One by one") }
    }
}

/** The combined review: the receipts with their checkbox and shop on top, then every product once. */
@Composable
internal fun BatchReviewContent(
    state: ReceiptImportState.Batch,
    shops: List<Shop>,
    scanner: ReceiptScanner,
    onOpenImage: (String) -> Unit,
    onIncluded: (Int, Boolean) -> Unit,
    onShop: (Int, String?) -> Unit,
    onProposedShop: (Int) -> Unit,
    onMove: (LineKey, LineBucket) -> Unit,
    onEdit: (key: LineKey, name: String, group: String, packSize: PackSize?) -> Unit,
    onSave: () -> Unit,
) {
    var editing by remember { mutableStateOf<LineKey?>(null) }
    var open by remember { mutableStateOf(setOf(LineBucket.KEEP, LineBucket.TIDY)) }
    var receiptsOpen by remember { mutableStateOf(true) }
    val batch = state.batch
    val included = batch.receipts.count { it.included }

    Column(modifier = Modifier.fillMaxSize()) {
        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (state.sorting) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Sorting the products…", style = MaterialTheme.typography.bodySmall)
            }
        }
        state.aiNote?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        LazyColumn(modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 8.dp)) {
            item(key = "header-receipts") {
                SectionHeader(
                    title = "Receipts ($included of ${batch.receipts.size})",
                    expanded = receiptsOpen,
                    onToggle = { receiptsOpen = !receiptsOpen },
                )
            }
            if (receiptsOpen) {
                itemsIndexed(batch.receipts) { index, receipt ->
                    ReceiptRow(
                        receipt = receipt,
                        shops = shops,
                        scanner = scanner,
                        onOpenImage = onOpenImage,
                        onIncluded = { onIncluded(index, it) },
                        onShop = { onShop(index, it) },
                        onProposedShop = { onProposedShop(index) },
                    )
                }
                if (included < batch.receipts.size) {
                    item(key = "unticked-hint") {
                        Text(
                            "Receipts without a tick come up one by one after saving, so you can check them.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                }
            }
            LineBucket.entries.forEach { bucket ->
                val inBucket = batch.lines.filter { it.line.bucket == bucket }
                if (inBucket.isEmpty() && bucket != LineBucket.KEEP) return@forEach
                item(key = "header-$bucket") {
                    SectionHeader(
                        title = "${bucketTitle(bucket)} (${inBucket.size})",
                        expanded = bucket in open,
                        onToggle = { open = if (bucket in open) open - bucket else open + bucket },
                    )
                }
                if (bucket in open) {
                    items(inBucket, key = { "product-${it.key}" }) { product ->
                        LineRow(
                            line = product.line,
                            price = priceText(product),
                            onMove = { onMove(product.key, it) },
                            onClick = { editing = product.key },
                        )
                    }
                }
            }
        }
        Button(
            onClick = onSave,
            enabled = included > 0 && !state.sorting,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Text(if (included == 1) "Save 1 receipt" else "Save $included receipts")
        }
    }

    editing?.let { key ->
        batch.decisions[key]?.let { line ->
            EditLineDialog(
                line = line,
                priceEditable = false,
                onSave = { name, _, group, pack ->
                    onEdit(key, name, group, pack)
                    editing = null
                },
                onDismiss = { editing = null },
            )
        }
    }
}

private fun priceText(product: BatchLine): String {
    val range =
        if (product.minCents == product.maxCents) {
            formatCents(product.minCents)
        } else {
            "${formatCents(product.minCents)} – ${formatCents(product.maxCents)}"
        }
    val perUnit = "$range per ${product.line.unit.label}"
    return if (product.count == 1) perUnit else "${product.count}× · $perUnit"
}

@Composable
private fun ReceiptRow(
    receipt: BatchReceipt,
    shops: List<Shop>,
    scanner: ReceiptScanner,
    onOpenImage: (String) -> Unit,
    onIncluded: (Boolean) -> Unit,
    onShop: (String?) -> Unit,
    onProposedShop: () -> Unit,
) {
    val review = receipt.review
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = receipt.included, onCheckedChange = onIncluded)
        Column(modifier = Modifier.weight(1f)) {
            Text("${review.boughtOn} · ${formatCents(review.totalCents)}", style = MaterialTheme.typography.bodyMedium)
            problemText(review)?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            review.readNote?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        ShopMenu(review, shops, onShop, onProposedShop, Modifier.weight(1f))
        review.image?.let {
            ReceiptThumbnail(
                it,
                scanner,
                onOpenImage,
                Modifier.padding(vertical = 4.dp).size(width = 40.dp, height = 56.dp),
            )
        }
    }
}

private fun problemText(review: ReceiptReview): String? =
    when {
        !review.totalFound -> "Total not found"
        !review.balanced -> "Off by ${formatCents(kotlin.math.abs(review.difference))}"
        !review.dateFound -> "Date not found"
        else -> null
    }

@Composable
private fun ShopMenu(
    review: ReceiptReview,
    shops: List<Shop>,
    onShop: (String?) -> Unit,
    onProposedShop: () -> Unit,
    modifier: Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val proposed = review.proposedShop?.let { "New: ${it.name}" }
    val label =
        when {
            review.createProposed && proposed != null -> proposed
            else -> shops.firstOrNull { it.id == review.shopId }?.label ?: "No shop"
        }
    Box(modifier = modifier, contentAlignment = Alignment.CenterEnd) {
        TextButton(onClick = { expanded = true }) { Text(label, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("No shop") },
                onClick = {
                    expanded = false
                    onShop(null)
                },
            )
            if (proposed != null) {
                DropdownMenuItem(
                    text = { Text(proposed) },
                    onClick = {
                        expanded = false
                        onProposedShop()
                    },
                )
            }
            shops.forEach { shop ->
                DropdownMenuItem(
                    text = { Text(shop.label) },
                    onClick = {
                        expanded = false
                        onShop(shop.id)
                    },
                )
            }
        }
    }
}
