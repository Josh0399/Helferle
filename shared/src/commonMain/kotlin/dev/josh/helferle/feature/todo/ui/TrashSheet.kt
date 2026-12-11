package dev.josh.helferle.feature.todo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.todo.domain.TodoItem
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_delete_forever
import helferle.shared.generated.resources.ic_restore
import org.jetbrains.compose.resources.painterResource

/** A permanent delete waiting for the user's confirmation. */
private sealed interface PendingDelete {
    data class One(
        val todo: TodoItem,
    ) : PendingDelete

    data object All : PendingDelete
}

/** Lists soft-deleted todos: restore them, or delete them for good after a confirmation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashSheet(
    trash: List<TodoItem>,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onEmptyTrash: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pending by remember { mutableStateOf<PendingDelete?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Trash",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                if (trash.isNotEmpty()) {
                    TextButton(onClick = { pending = PendingDelete.All }) {
                        Text("Empty trash", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (trash.isEmpty()) {
                Text(
                    text = "The trash is empty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            } else {
                LazyColumn {
                    items(trash, key = { it.id }) { todo ->
                        TrashRow(
                            todo = todo,
                            onRestore = { onRestore(todo.id) },
                            onDeleteForever = { pending = PendingDelete.One(todo) },
                        )
                    }
                }
            }
        }
    }

    pending?.let { request ->
        ConfirmDeleteDialog(
            request = request,
            onConfirm = {
                when (request) {
                    is PendingDelete.One -> onDeleteForever(request.todo.id)
                    PendingDelete.All -> onEmptyTrash()
                }
                pending = null
            },
            onDismiss = { pending = null },
        )
    }
}

@Composable
private fun TrashRow(
    todo: TodoItem,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
) {
    ListItem(
        // Transparent, so rows blend into the sheet's own background colour.
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        trailingContent = {
            Row {
                IconButton(onClick = onRestore) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_restore),
                        contentDescription = "Restore ${todo.title}",
                    )
                }
                IconButton(onClick = onDeleteForever) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_delete_forever),
                        contentDescription = "Delete ${todo.title} forever",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    ) {
        Text(todo.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ConfirmDeleteDialog(
    request: PendingDelete,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val (title, text) =
        when (request) {
            is PendingDelete.One -> "Delete forever?" to "\"${request.todo.title}\" will be gone for good."
            PendingDelete.All -> "Empty trash?" to "All todos in the trash will be gone for good."
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text("$text This cannot be undone.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Delete", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
