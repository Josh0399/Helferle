package dev.josh.helferle.feature.todo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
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
import dev.josh.helferle.core.ui.TrashButton
import dev.josh.helferle.core.ui.TrashEntry
import dev.josh.helferle.core.ui.TrashSheet
import dev.josh.helferle.core.ui.rememberDragOrder
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoItem
import dev.josh.helferle.feature.todo.domain.TodoPriority
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_calendar
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun TodoScreen(
    viewModel: TodoViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Soft delete plus an undo snackbar: quick for the user, and nothing is lost by accident.
    val deleteWithUndo: (TodoItem) -> Unit = { todo ->
        viewModel.delete(todo.id)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val result =
                snackbarHostState.showSnackbar(
                    message = "Moved to trash",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Long,
                )
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(todo.id)
        }
    }

    TodoContent(
        state = state,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onAdd = viewModel::add,
        onUpdate = viewModel::update,
        onCompletedChange = viewModel::setCompleted,
        onDelete = deleteWithUndo,
        onRestore = viewModel::restore,
        onDeleteForever = viewModel::deleteForever,
        onEmptyTrash = viewModel::emptyTrash,
        onMove = viewModel::move,
        onToggleSortByDate = viewModel::toggleSortByDate,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TodoContent(
    state: TodoUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onAdd: (String) -> Unit,
    onUpdate: (id: String, draft: TodoDraft) -> Unit,
    onCompletedChange: (id: String, completed: Boolean) -> Unit,
    onDelete: (TodoItem) -> Unit,
    onRestore: (id: String) -> Unit,
    onDeleteForever: (id: String) -> Unit,
    onEmptyTrash: () -> Unit,
    onMove: (id: String, afterId: String?) -> Unit,
    onToggleSortByDate: () -> Unit,
) {
    var editor by remember { mutableStateOf<TodoItem?>(null) }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    val open = remember(state.groups) { state.groups.flatMap { it.todos } }
    val priorities = remember(open) { open.associate { it.id to it.priority } }
    val listState = rememberLazyListState()
    val order = rememberDragOrder(open) { it.id }
    // A todo only swaps places inside its own priority group.
    val reorderState =
        rememberReorderableLazyListState(listState) { from, to ->
            if (priorities[from.key] == priorities[to.key]) order.move(from.key, to.key)
        }
    // Read through state, so a drag that started before an update still drops into the current list.
    val drop by rememberUpdatedState { id: String ->
        if (order.rows != open) {
            onMove(id, order.idAbove(id)?.takeIf { priorities[it] == priorities[id] })
        }
    }
    KeepScrollPosition(listState, key = state.completed.map { it.id })

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Todos") },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    // Selected: sorted by date. Not selected: the order set by dragging.
                    FilterChip(
                        selected = state.sortByDate,
                        onClick = onToggleSortByDate,
                        label = { Text("By date") },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(Res.drawable.ic_calendar),
                                contentDescription = null,
                                modifier = Modifier.size(FilterChipDefaults.IconSize),
                            )
                        },
                    )
                    TrashButton(count = state.trash.size, onClick = { showTrash = true })
                },
                scrollBehavior = scrollBehavior,
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            QuickAddField(
                placeholder = "Add a todo",
                onAdd = onAdd,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            when {
                state.loading -> {
                    CenteredBox { CircularProgressIndicator() }
                }

                open.isEmpty() && state.completed.isEmpty() -> {
                    EmptyState(title = "Nothing to do", text = "Add your first todo above.")
                }

                else -> {
                    // A lone group without priority needs no heading.
                    val showHeaders = state.groups.any { it.priority != TodoPriority.NONE }
                    val rows = order.rows.groupBy { it.priority }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        state.groups.forEachIndexed { index, group ->
                            if (showHeaders) {
                                item(key = "group-${group.priority.name}") {
                                    GroupHeader(group.priority, divider = index > 0, modifier = Modifier.animateItem())
                                }
                            }
                            items(rows[group.priority].orEmpty(), key = { it.id }) { todo ->
                                ReorderableItem(
                                    reorderState,
                                    key = todo.id,
                                    enabled = !state.sortByDate,
                                ) { isDragging ->
                                    Lifted(isDragging) {
                                        TodoRow(
                                            todo = todo,
                                            today = state.today,
                                            onCompletedChange = { onCompletedChange(todo.id, it) },
                                            onClick = { editor = todo },
                                            onDelete = { onDelete(todo) },
                                            dragHandle =
                                                if (state.sortByDate) {
                                                    null
                                                } else {
                                                    { DragHandle(todo.title, onDragStopped = { drop(todo.id) }) }
                                                },
                                        )
                                    }
                                }
                            }
                        }
                        if (state.completed.isNotEmpty()) {
                            item(key = "completed-header") {
                                CollapsibleHeader(
                                    text = "Completed (${state.completed.size})",
                                    expanded = showCompleted,
                                    onToggle = { showCompleted = !showCompleted },
                                )
                            }
                            if (showCompleted) {
                                todoItems(state.completed, state, onCompletedChange, onDelete) { editor = it }
                            }
                        }
                    }
                }
            }
        }
    }

    editor?.let { todo ->
        TodoEditorSheet(
            initial = todo.toDraft(),
            today = state.today,
            onSave = { draft ->
                onUpdate(todo.id, draft)
                editor = null
            },
            onDelete = {
                editor = null
                onDelete(todo)
            },
            onDismiss = { editor = null },
        )
    }

    if (showTrash) {
        TrashSheet(
            entries = state.trash.map { TrashEntry(it.id, it.title) },
            noun = "todos",
            onRestore = onRestore,
            onDeleteForever = onDeleteForever,
            onEmptyTrash = onEmptyTrash,
            onDismiss = { showTrash = false },
        )
    }
}

/** Separates the priority groups. */
@Composable
private fun GroupHeader(
    priority: TodoPriority,
    divider: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (divider) HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        Row(
            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (priority != TodoPriority.NONE) PriorityFlag(priority)
            Text(
                text = if (priority == TodoPriority.NONE) "No priority" else priority.label,
                style = MaterialTheme.typography.titleSmall,
                color = priority.color(),
            )
        }
    }
}

/** The completed todos: not draggable, but aligned with the open ones. */
private fun LazyListScope.todoItems(
    todos: List<TodoItem>,
    state: TodoUiState,
    onCompletedChange: (String, Boolean) -> Unit,
    onDelete: (TodoItem) -> Unit,
    onEdit: (TodoItem) -> Unit,
) {
    items(todos, key = { it.id }) { todo ->
        TodoRow(
            todo = todo,
            today = state.today,
            onCompletedChange = { onCompletedChange(todo.id, it) },
            onClick = { onEdit(todo) },
            onDelete = { onDelete(todo) },
            modifier = Modifier.animateItem(),
            dragHandle =
                if (state.sortByDate) {
                    null
                } else {
                    { Spacer(Modifier.width(DRAG_HANDLE_WIDTH)) }
                },
        )
    }
}
