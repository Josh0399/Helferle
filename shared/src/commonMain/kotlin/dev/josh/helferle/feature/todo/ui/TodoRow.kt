package dev.josh.helferle.feature.todo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.josh.helferle.core.ui.SwipeToTrashBox
import dev.josh.helferle.feature.todo.domain.TodoItem
import dev.josh.helferle.feature.todo.domain.TodoPriority
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_calendar
import helferle.shared.generated.resources.ic_flag
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.painterResource

/** One todo in the list. Tap to edit, swipe left to move it to the trash. */
@Composable
fun TodoRow(
    todo: TodoItem,
    today: LocalDate?,
    onCompletedChange: (Boolean) -> Unit,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    /** The drag grip, or the space for it; null when the list is sorted by date. */
    dragHandle: (@Composable () -> Unit)? = null,
) {
    SwipeToTrashBox(onDelete = onDelete, modifier = modifier) {
        ListItem(
            modifier = Modifier.clickable(onClick = onClick),
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            leadingContent = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    dragHandle?.invoke()
                    Checkbox(checked = todo.completed, onCheckedChange = onCompletedChange)
                }
            },
            supportingContent = supportingContent(todo, today),
            trailingContent =
                todo.priority.takeIf { it != TodoPriority.NONE }?.let { priority ->
                    { PriorityFlag(priority) }
                },
        ) {
            Text(
                text = todo.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDecoration = if (todo.completed) TextDecoration.LineThrough else null,
                color =
                    if (todo.completed) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
            )
        }
    }
}

/** Notes preview and due label. Returns null when there is nothing to show, so the row stays compact. */
private fun supportingContent(
    todo: TodoItem,
    today: LocalDate?,
): (@Composable () -> Unit)? {
    val due = if (todo.dueDate != null && today != null) dueLabel(todo.dueDate, todo.dueTime, today) else null
    if (todo.notes == null && due == null) return null
    return {
        Column {
            todo.notes?.let {
                Text(text = it, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            due?.let { DueText(it, dimmed = todo.completed) }
        }
    }
}

@Composable
private fun DueText(
    label: DueLabel,
    dimmed: Boolean,
) {
    val color =
        when {
            dimmed -> MaterialTheme.colorScheme.onSurfaceVariant
            label.urgency == DueUrgency.OVERDUE -> MaterialTheme.colorScheme.error
            label.urgency == DueUrgency.TODAY -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        modifier = Modifier.padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painter = painterResource(Res.drawable.ic_calendar),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(14.dp),
        )
        Text(text = label.text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

@Composable
fun PriorityFlag(priority: TodoPriority) {
    Icon(
        painter = painterResource(Res.drawable.ic_flag),
        contentDescription = "${priority.label} priority",
        tint = priority.color(),
        modifier = Modifier.size(20.dp),
    )
}

val TodoPriority.label: String
    get() = name.lowercase().replaceFirstChar { it.uppercase() }

@Composable
fun TodoPriority.color(): Color =
    when (this) {
        TodoPriority.NONE -> MaterialTheme.colorScheme.onSurfaceVariant
        TodoPriority.LOW -> MaterialTheme.colorScheme.tertiary
        TodoPriority.MEDIUM -> MaterialTheme.colorScheme.secondary
        TodoPriority.HIGH -> MaterialTheme.colorScheme.error
    }
