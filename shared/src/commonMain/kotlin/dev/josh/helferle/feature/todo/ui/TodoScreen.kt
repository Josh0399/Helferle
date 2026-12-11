
package dev.josh.helferle.feature.todo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

@Composable
fun TodoScreen(presenter: TodoPresenter) {
    val todos by presenter.todos.collectAsState()

    var title by remember { mutableStateOf("") }

    Scaffold { innerPadding ->

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Screen heading.
            Text(
                text = "My Todos",
                style = MaterialTheme.typography.headlineMedium,
            )

            // Input field and Add button.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("New todo") },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                )

                Button(
                    onClick = {
                        presenter.add(title)
                        title = ""
                    },
                    enabled = title.isNotBlank(),
                ) {
                    Text("Add")
                }
            }

            HorizontalDivider()

            // Empty state.
            if (todos.isEmpty()) {
                Text(
                    text = "No todos yet. Add your first task!",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(
                        items = todos,
                        key = { it.id },
                    ) { todo ->

                        Row(
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Completion checkbox.
                            Checkbox(
                                checked = todo.completed,
                                onCheckedChange = { checked ->
                                    presenter.setCompleted(todo.id, checked)
                                },
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                            ) {
                                Text(
                                    text = todo.title,
                                    style =
                                        MaterialTheme.typography.bodyLarge.copy(
                                            textDecoration =
                                                if (todo.completed) {
                                                    TextDecoration.LineThrough
                                                } else {
                                                    TextDecoration.None
                                                },
                                        ),
                                    color =
                                        if (todo.completed) {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                )

                                // Optional notes.
                                todo.notes?.let { notes ->
                                    if (notes.isNotBlank()) {
                                        Text(
                                            text = notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }

                                // Optional due date and time.
                                val dueText =
                                    listOfNotNull(
                                        todo.dueDate,
                                        todo.dueTime,
                                    ).joinToString(" ")

                                if (dueText.isNotBlank()) {
                                    Text(
                                        text = dueText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.secondary,
                                    )
                                }

                                // Priority.
                                Text(
                                    text = "Priority: ${todo.priority}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            // Delete button.
                            TextButton(
                                onClick = {
                                    presenter.delete(todo.id)
                                },
                            ) {
                                Text(
                                    text = "Delete",
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }

                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }
}
