package dev.josh.helferle.feature.todo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.todo.domain.TodoItem
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_restore
import org.jetbrains.compose.resources.painterResource

/** Lists soft-deleted todos. Nothing is deleted for good here: restore is the only action. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashSheet(
    trash: List<TodoItem>,
    onRestore: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                text = "Trash",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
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
                        ListItem(
                            // Transparent, so rows blend into the sheet's own background colour.
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            trailingContent = {
                                IconButton(onClick = { onRestore(todo.id) }) {
                                    Icon(
                                        painter = painterResource(Res.drawable.ic_restore),
                                        contentDescription = "Restore ${todo.title}",
                                    )
                                }
                            },
                        ) {
                            Text(todo.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}
