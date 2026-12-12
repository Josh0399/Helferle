package dev.josh.helferle.core.ui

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
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_delete_forever
import helferle.shared.generated.resources.ic_restore
import org.jetbrains.compose.resources.painterResource

/** One row in a [TrashSheet]: just what the sheet needs to show, whatever the feature. */
data class TrashEntry(
    val id: String,
    val title: String,
)

/** A permanent delete waiting for the user's confirmation. */
private sealed interface PendingDelete {
    data class One(
        val entry: TrashEntry,
    ) : PendingDelete

    data object All : PendingDelete
}

/**
 * Lists soft-deleted entries: restore them, or delete them for good after a confirmation.
 * Pass [onEmptyTrash] = null to hide the "Empty trash" button.
 *
 * @param noun plural name of the entries, used in the "Empty trash" dialog ("todos", "items").
 * @param deleteForeverNote extra sentence for the single delete dialog, for example what else is removed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashSheet(
    entries: List<TrashEntry>,
    noun: String,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onEmptyTrash: (() -> Unit)?,
    onDismiss: () -> Unit,
    title: String = "Trash",
    deleteForeverNote: String? = null,
) {
    var pending by remember { mutableStateOf<PendingDelete?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).padding(vertical = 8.dp),
                )
                if (onEmptyTrash != null && entries.isNotEmpty()) {
                    TextButton(onClick = { pending = PendingDelete.All }) {
                        Text("Empty trash", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (entries.isEmpty()) {
                Text(
                    text = "The trash is empty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            } else {
                LazyColumn {
                    items(entries, key = { it.id }) { entry ->
                        TrashRow(
                            entry = entry,
                            onRestore = { onRestore(entry.id) },
                            onDeleteForever = { pending = PendingDelete.One(entry) },
                        )
                    }
                }
            }
        }
    }

    pending?.let { request ->
        val (dialogTitle, text) =
            when (request) {
                is PendingDelete.One -> {
                    "Delete forever?" to
                        listOfNotNull(
                            "\"${request.entry.title}\" will be gone for good.",
                            deleteForeverNote,
                        ).joinToString(" ")
                }

                PendingDelete.All -> {
                    "Empty trash?" to "All $noun in the trash will be gone for good."
                }
            }
        ConfirmDeleteDialog(
            title = dialogTitle,
            text = text,
            onConfirm = {
                when (request) {
                    is PendingDelete.One -> onDeleteForever(request.entry.id)
                    PendingDelete.All -> onEmptyTrash?.invoke()
                }
                pending = null
            },
            onDismiss = { pending = null },
        )
    }
}

@Composable
private fun TrashRow(
    entry: TrashEntry,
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
                        contentDescription = "Restore ${entry.title}",
                    )
                }
                IconButton(onClick = onDeleteForever) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_delete_forever),
                        contentDescription = "Delete ${entry.title} forever",
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    ) {
        Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Confirmation for anything that cannot be undone (ADR 0006). */
@Composable
fun ConfirmDeleteDialog(
    title: String,
    text: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String = "Delete",
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text("$text This cannot be undone.") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
