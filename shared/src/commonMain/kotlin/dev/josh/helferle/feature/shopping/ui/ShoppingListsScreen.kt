package dev.josh.helferle.feature.shopping.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.core.ui.EmptyState
import dev.josh.helferle.core.ui.QuickAddField
import dev.josh.helferle.core.ui.SwipeToTrashBox
import dev.josh.helferle.core.ui.TrashButton
import dev.josh.helferle.core.ui.TrashEntry
import dev.josh.helferle.core.ui.TrashSheet
import dev.josh.helferle.feature.shopping.domain.ShoppingList
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_delete
import helferle.shared.generated.resources.ic_edit
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

/**
 * All shopping lists. Tap a list to open it. The trash icon (or a swipe to the left) moves a list,
 * with its items, to the trash; the snackbar offers undo.
 */
@Composable
fun ShoppingListsScreen(
    viewModel: ShoppingListsViewModel,
    onBack: () -> Unit,
    onOpenList: (String) -> Unit,
    /** Null where receipts cannot be imported. */
    onImportReceipt: (() -> Unit)? = null,
    onOpenProducts: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val deleteWithUndo: (ShoppingList) -> Unit = { list ->
        viewModel.delete(list.id)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result =
                snackbarHostState.showSnackbar(
                    message = "\"${list.name}\" moved to trash",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Long,
                )
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(list.id)
        }
    }

    ShoppingListsContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onOpenList = onOpenList,
        onImportReceipt = onImportReceipt,
        onOpenProducts = onOpenProducts,
        // A new list opens right away, so items can be added without an extra tap.
        onAdd = { name -> viewModel.add(name, onCreated = onOpenList) },
        onRename = viewModel::rename,
        onDelete = deleteWithUndo,
        onRestore = viewModel::restore,
        onDeleteForever = viewModel::deleteForever,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShoppingListsContent(
    state: ShoppingListsUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onOpenList: (String) -> Unit,
    onImportReceipt: (() -> Unit)?,
    onOpenProducts: () -> Unit,
    onAdd: (String) -> Unit,
    onRename: (id: String, name: String) -> Unit,
    onDelete: (ShoppingList) -> Unit,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
) {
    var renaming by remember { mutableStateOf<ShoppingList?>(null) }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Shopping") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    TextButton(onClick = onOpenProducts) { Text("Products") }
                    onImportReceipt?.let { TextButton(onClick = it) { Text("Receipt") } }
                    TrashButton(onClick = { showTrash = true })
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            QuickAddField(
                placeholder = "New list",
                onAdd = onAdd,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            when {
                state.loading -> {
                    CenteredBox { CircularProgressIndicator() }
                }

                state.lists.isEmpty() -> {
                    EmptyState(title = "No lists yet", text = "Create your first shopping list above.")
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        items(state.lists, key = { it.id }) { list ->
                            ListRow(
                                list = list,
                                onClick = { onOpenList(list.id) },
                                onRename = { renaming = list },
                                onDelete = { onDelete(list) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
            }
        }
    }

    renaming?.let { list ->
        RenameDialog(
            initial = list.name,
            onConfirm = { name ->
                onRename(list.id, name)
                renaming = null
            },
            onDismiss = { renaming = null },
        )
    }

    if (showTrash) {
        TrashSheet(
            entries = state.trash.map { TrashEntry(it.id, it.name) },
            noun = "lists",
            title = "Deleted lists",
            deleteForeverNote = "Its items are deleted too.",
            onRestore = onRestore,
            onDeleteForever = onDeleteForever,
            onEmptyTrash = null,
            onDismiss = { showTrash = false },
        )
    }
}

@Composable
private fun ListRow(
    list: ShoppingList,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SwipeToTrashBox(onDelete = onDelete, modifier = modifier) {
        ListItem(
            modifier = Modifier.clickable(onClick = onClick),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            supportingContent = {
                Column {
                    Text(countLabel(list))
                    list.shop?.let { Text(it.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            },
            trailingContent = {
                Row {
                    IconButton(onClick = onRename) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_edit),
                            contentDescription = "Rename ${list.name}",
                        )
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_delete),
                            contentDescription = "Delete ${list.name}",
                        )
                    }
                }
            },
        ) {
            Text(list.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

private fun countLabel(list: ShoppingList): String =
    when {
        list.openCount == 0 && list.checkedCount == 0 -> "Empty"
        list.checkedCount == 0 -> "${list.openCount} to buy"
        else -> "${list.openCount} to buy · ${list.checkedCount} in cart"
    }

@Composable
private fun RenameDialog(
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Rename list") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onConfirm(name) }),
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name) }, enabled = name.isNotBlank()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
