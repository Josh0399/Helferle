package dev.josh.helferle.feature.todo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LargeTopAppBar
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.CenteredBox
import dev.josh.helferle.core.ui.CollapsibleHeader
import dev.josh.helferle.core.ui.EmptyState
import dev.josh.helferle.core.ui.QuickAddField
import dev.josh.helferle.core.ui.TrashButton
import dev.josh.helferle.core.ui.TrashEntry
import dev.josh.helferle.core.ui.TrashSheet
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoItem
import kotlinx.coroutines.launch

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
) {
    var editor by remember { mutableStateOf<TodoItem?>(null) }
    var showTrash by rememberSaveable { mutableStateOf(false) }
    var showCompleted by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text("Todos") },
                navigationIcon = { BackButton(onBack) },
                actions = { TrashButton(count = state.trash.size, onClick = { showTrash = true }) },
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

                state.open.isEmpty() && state.completed.isEmpty() -> {
                    EmptyState(title = "Nothing to do", text = "Add your first todo above.")
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        todoItems(state.open, state, onCompletedChange, onDelete) { editor = it }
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
        )
    }
}
