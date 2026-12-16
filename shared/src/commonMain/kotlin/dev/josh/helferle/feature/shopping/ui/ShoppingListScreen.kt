package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.core.ui.CollapsibleHeader
import dev.josh.helferle.core.ui.DRAG_HANDLE_WIDTH
import dev.josh.helferle.core.ui.DragHandle
import dev.josh.helferle.core.ui.EmptyState
import dev.josh.helferle.core.ui.KeepScrollPosition
import dev.josh.helferle.core.ui.Lifted
import dev.josh.helferle.core.ui.QuickAddField
import dev.josh.helferle.core.ui.SwipeToTrashBox
import dev.josh.helferle.core.ui.TrashButton
import dev.josh.helferle.core.ui.TrashEntry
import dev.josh.helferle.core.ui.TrashSheet
import dev.josh.helferle.core.ui.rememberDragOrder
import dev.josh.helferle.feature.shopping.domain.Shop
import dev.josh.helferle.feature.shopping.domain.ShopDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingItem
import dev.josh.helferle.feature.shopping.domain.ShoppingItemDraft
import dev.josh.helferle.feature.shopping.domain.ShoppingUnit
import dev.josh.helferle.feature.shopping.domain.formatAmount
import dev.josh.helferle.feature.shopping.domain.formatQuantity
import dev.josh.helferle.feature.shopping.domain.suggestNames
import dev.josh.helferle.feature.shopping.price.EstimateSource
import dev.josh.helferle.feature.shopping.price.ListTotal
import dev.josh.helferle.feature.shopping.price.PriceEstimate
import dev.josh.helferle.feature.shopping.price.PriceUnit
import dev.josh.helferle.feature.shopping.price.formatCents
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import helferle.shared.generated.resources.ic_remove
import helferle.shared.generated.resources.ic_shopping_cart
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * One shopping list. Checked items move to "In cart". "Shopping done" clears the list: all items, checked
 * or not, go to the trash at once (soft delete, with undo). If items are still unchecked, it asks first.
 */
@Composable
fun ShoppingListScreen(
    viewModel: ShoppingListViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Soft delete plus an undo snackbar, for single items and for "Shopping done".
    val trashWithUndo: (ids: List<String>, message: String) -> Unit = { ids, message ->
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(ids)
        }
    }

    ShoppingListContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onAdd = viewModel::add,
        onUpdate = viewModel::update,
        onCheckedChange = viewModel::setChecked,
        onChangeQuantity = viewModel::changeQuantity,
        onDelete = { item ->
            viewModel.delete(item.id)
            trashWithUndo(listOf(item.id), "Moved to trash")
        },
        onFinishShopping = {
            viewModel.finishShopping { ids ->
                if (ids.isNotEmpty()) trashWithUndo(ids, itemCount(ids.size) + " moved to trash")
            }
        },
        onRestore = { viewModel.restore(listOf(it)) },
        onDeleteForever = viewModel::deleteForever,
        onEmptyTrash = viewModel::emptyTrash,
        onMove = viewModel::move,
        onAutomaticPrice = viewModel::automaticPrice,
        onChooseProduct = viewModel::chooseProduct,
        onTypePrice = viewModel::typePrice,
        onRememberPrice = viewModel::rememberPrice,
        onSelectShop = viewModel::setShop,
        onCreateShop = viewModel::createShop,
        onUpdateShop = viewModel::updateShop,
        onDeleteShop = { shop ->
            viewModel.deleteShop(shop.id)
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                val result =
                    snackbarHostState.showSnackbar(
                        message = "\"${shop.name}\" deleted",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Long,
                    )
                if (result == SnackbarResult.ActionPerformed) viewModel.restoreShop(shop.id)
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShoppingListContent(
    state: ShoppingListUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onUpdate: (id: String, draft: ShoppingItemDraft) -> Unit,
    onCheckedChange: (id: String, checked: Boolean) -> Unit,
    onChangeQuantity: (id: String, delta: Double) -> Unit,
    onDelete: (ShoppingItem) -> Unit,
    onFinishShopping: () -> Unit,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onMove: (id: String, afterId: String?) -> Unit,
    onAutomaticPrice: (itemId: String) -> Unit,
    onChooseProduct: (itemId: String, productId: String) -> Unit,
    onTypePrice: (itemId: String, cents: Int) -> Unit,
    onRememberPrice: (itemId: String, productName: String, group: String, cents: Int, unit: PriceUnit) -> Unit,
    onSelectShop: (shopId: String?) -> Unit,
    onCreateShop: (ShopDraft) -> Unit,
    onUpdateShop: (id: String, draft: ShopDraft) -> Unit,
    onDeleteShop: (Shop) -> Unit,
) {
    var editor by remember { mutableStateOf<ShoppingItem?>(null) }
    // Only the id is kept; the item itself is looked up in the current state, so the sheet never shows stale data.
    var priceItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    var showCart by rememberSaveable { mutableStateOf(true) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var showShops by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val listState = rememberLazyListState()
    val order = rememberDragOrder(state.open) { it.id }
    val reorderState = rememberReorderableLazyListState(listState) { from, to -> order.move(from.key, to.key) }
    // Read through state, so a drag that started before an update still drops into the current list.
    val drop by rememberUpdatedState { id: String ->
        if (order.rows != state.open) onMove(id, order.idAbove(id))
    }
    KeepScrollPosition(listState, key = state.checked.map { it.id })

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(state.list?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { BackButton(onBack) },
                actions = { TrashButton(onClick = { showTrash = true }) },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            if (state.checked.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    // Unchecked items would be cleared too, so ask first; with everything checked, just do it.
                    onClick = { if (state.open.isNotEmpty()) confirmClear = true else onFinishShopping() },
                    icon = {
                        Icon(
                            painter = painterResource(Res.drawable.ic_shopping_cart),
                            contentDescription = null,
                        )
                    },
                    text = { Text("Shopping done") },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when {
                state.loading -> {
                    CenteredBox { CircularProgressIndicator() }
                }

                state.list == null -> {
                    EmptyState(title = "List not found", text = "It may have been deleted. Go back to your lists.")
                }

                else -> {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AssistChip(
                            onClick = { showShops = true },
                            label = {
                                Text(
                                    state.list.shop?.label ?: "Add shop",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.weight(1f))
                        TotalLine(state.total)
                    }
                    QuickAddField(
                        placeholder = "Add an item",
                        onAdd = onAdd,
                        suggestions = { suggestNames(state.trash, it) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                    if (state.open.isEmpty() && state.checked.isEmpty()) {
                        EmptyState(title = "Nothing to buy", text = "Add your first item above.")
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            // Room at the bottom so the "Shopping done" button never covers the last row.
                            contentPadding = PaddingValues(bottom = 96.dp),
                        ) {
                            items(order.rows, key = { it.id }) { item ->
                                ReorderableItem(reorderState, key = item.id) { isDragging ->
                                    Lifted(isDragging) {
                                        ItemRow(
                                            item = item,
                                            estimate = state.estimates[item.id],
                                            onPriceClick = { priceItemId = item.id },
                                            onCheckedChange = { onCheckedChange(item.id, it) },
                                            onChangeQuantity = { onChangeQuantity(item.id, it) },
                                            onClick = { editor = item },
                                            onDelete = { onDelete(item) },
                                            dragHandle = { DragHandle(item.name, onDragStopped = { drop(item.id) }) },
                                        )
                                    }
                                }
                            }
                            if (state.checked.isNotEmpty()) {
                                item(key = "cart-header") {
                                    CollapsibleHeader(
                                        text = "In cart (${state.checked.size})",
                                        expanded = showCart,
                                        onToggle = { showCart = !showCart },
                                    )
                                }
                                if (showCart) {
                                    shoppingItems(
                                        items = state.checked,
                                        estimates = state.estimates,
                                        onCheckedChange = onCheckedChange,
                                        onChangeQuantity = onChangeQuantity,
                                        onDelete = onDelete,
                                        onPrice = { priceItemId = it.id },
                                    ) {
                                        editor = it
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    editor?.let { item ->
        ShoppingItemEditorSheet(
            initial = item.toDraft(),
            onSave = { draft ->
                onUpdate(item.id, draft)
                editor = null
            },
            onDelete = {
                editor = null
                onDelete(item)
            },
            onDismiss = { editor = null },
        )
    }

    state.list?.let { list ->
        val priced = (state.open + state.checked).firstOrNull { it.id == priceItemId }
        if (priced != null) {
            PriceSheet(
                item = priced,
                estimate = state.estimates[priced.id],
                book = state.book,
                shops = state.shops,
                onAutomatic = { onAutomaticPrice(priced.id) },
                onChoose = { onChooseProduct(priced.id, it) },
                onTypePrice = { onTypePrice(priced.id, it) },
                onRemember = { name, group, cents, unit -> onRememberPrice(priced.id, name, group, cents, unit) },
                onDismiss = { priceItemId = null },
            )
        }
    }

    if (showShops) {
        ShopPickerSheet(
            shops = state.shops,
            selectedId = state.list?.shop?.id,
            onSelect = {
                onSelectShop(it)
                showShops = false
            },
            onCreate = {
                onCreateShop(it)
                showShops = false
            },
            onUpdate = onUpdateShop,
            onDelete = onDeleteShop,
            onDismiss = { showShops = false },
        )
    }

    if (confirmClear) {
        ClearListDialog(
            uncheckedCount = state.open.size,
            onConfirm = {
                confirmClear = false
                onFinishShopping()
            },
            onDismiss = { confirmClear = false },
        )
    }

    if (showTrash) {
        TrashSheet(
            entries = state.trash.map { TrashEntry(it.id, it.name) },
            noun = "items",
            onRestore = onRestore,
            onDeleteForever = onDeleteForever,
            onEmptyTrash = onEmptyTrash,
            onDismiss = { showTrash = false },
        )
    }
}

private fun LazyListScope.shoppingItems(
    items: List<ShoppingItem>,
    estimates: Map<String, PriceEstimate>,
    onCheckedChange: (String, Boolean) -> Unit,
    onChangeQuantity: (String, Double) -> Unit,
    onDelete: (ShoppingItem) -> Unit,
    onPrice: (ShoppingItem) -> Unit,
    onEdit: (ShoppingItem) -> Unit,
) {
    items(items, key = { it.id }) { item ->
        ItemRow(
            item = item,
            estimate = estimates[item.id],
            onPriceClick = { onPrice(item) },
            onCheckedChange = { onCheckedChange(item.id, it) },
            onChangeQuantity = { onChangeQuantity(item.id, it) },
            onClick = { onEdit(item) },
            onDelete = { onDelete(item) },
            modifier = Modifier.animateItem(),
        )
    }
}

@Composable
private fun ItemRow(
    item: ShoppingItem,
    estimate: PriceEstimate?,
    onPriceClick: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    onChangeQuantity: (delta: Double) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** Only open items can be dragged; the others leave the space empty to stay aligned. */
    dragHandle: @Composable () -> Unit = { Spacer(Modifier.width(DRAG_HANDLE_WIDTH)) },
) {
    val colors = MaterialTheme.colorScheme
    val textColor = if (item.checked) colors.onSurfaceVariant else colors.onSurface
    SwipeToTrashBox(onDelete = onDelete, modifier = modifier) {
        ListItem(
            modifier = Modifier.clickable(onClick = onClick),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    dragHandle()
                    Checkbox(checked = item.checked, onCheckedChange = onCheckedChange)
                }
            },
            supportingContent = { PriceLine(estimate, onPriceClick) },
            trailingContent = {
                if (item.checked) {
                    AmountText(item)
                } else {
                    AmountStepper(item, onChangeQuantity)
                }
            },
        ) {
            Text(
                text = item.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (item.checked) TextDecoration.LineThrough else null,
                color = textColor,
            )
        }
    }
}

/** "- 2 +" on open items: one tap per step, no editor needed. Minus never goes down to zero. */
@Composable
private fun AmountStepper(
    item: ShoppingItem,
    onChangeQuantity: (delta: Double) -> Unit,
) {
    val step = item.unit.step
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChangeQuantity(-step) }, enabled = item.quantity > step) {
            Icon(painter = painterResource(Res.drawable.ic_remove), contentDescription = "Less ${item.name}")
        }
        AmountText(item, modifier = Modifier.widthIn(min = 24.dp))
        IconButton(onClick = { onChangeQuantity(step) }) {
            Icon(painter = painterResource(Res.drawable.ic_add), contentDescription = "More ${item.name}")
        }
    }
}

/** Pieces are the default, so they show as a bare number ("2"); other units keep their code ("0.5 kg"). */
@Composable
private fun AmountText(
    item: ShoppingItem,
    modifier: Modifier = Modifier,
) {
    Text(
        text =
            if (item.unit ==
                ShoppingUnit.PCS
            ) {
                formatAmount(item.quantity)
            } else {
                formatQuantity(item.quantity, item.unit)
            },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier,
    )
}

/** Asked before "Shopping done" when items are still unchecked. Soft delete, so it can be undone. */
@Composable
private fun ClearListDialog(
    uncheckedCount: Int,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear the list?") },
        text = {
            Text(
                if (uncheckedCount ==
                    1
                ) {
                    "1 item is still unchecked."
                } else {
                    "$uncheckedCount items are still unchecked."
                },
            )
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Clear list") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun itemCount(count: Int) = if (count == 1) "1 item" else "$count items"

/** "≈ 1,35 €" under the item name. A tap opens the price sheet. Without a price it invites to add one. */
@Composable
private fun PriceLine(
    estimate: PriceEstimate?,
    onClick: () -> Unit,
) {
    val text =
        when {
            estimate == null -> "Add price"
            estimate.source == EstimateSource.TYPED -> formatCents(estimate.lineCents)
            estimate.otherShop -> "≈ ${formatCents(estimate.lineCents)} · other shop"
            else -> "≈ ${formatCents(estimate.lineCents)}"
        }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = if (estimate == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clickable(onClick = onClick).padding(vertical = 4.dp),
    )
}

/** The list total. Hidden while nothing has a price. Items without a price are counted, not guessed. */
@Composable
private fun TotalLine(total: ListTotal) {
    if (total.known == 0) return
    val missing =
        when (total.unknown) {
            0 -> ""
            1 -> " · 1 item without a price"
            else -> " · ${total.unknown} items without a price"
        }
    Text(
        text = "Total ≈ ${formatCents(total.cents)}$missing",
        style = MaterialTheme.typography.titleSmall,
        textAlign = TextAlign.End,
        modifier = Modifier.padding(start = 8.dp),
    )
}
