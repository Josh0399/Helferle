package dev.josh.helferle.feature.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.josh.helferle.feature.assistant.domain.ActionCard
import dev.josh.helferle.feature.assistant.domain.ActionStatus

/** A change the AI asked for: what it is, its state, and what the user can do with it. */
@Composable
fun ActionCardBubble(
    summary: String,
    card: ActionCard,
    onConfirm: () -> Unit,
    onDiscard: () -> Unit,
    onUndo: () -> Unit,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            Text(summary, style = MaterialTheme.typography.bodyLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = statusLabel(card.status),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(vertical = 12.dp),
                )
                when (card.status) {
                    ActionStatus.OPEN -> {
                        TextButton(onClick = onDiscard) { Text("Discard") }
                        Button(onClick = onConfirm) { Text("Confirm") }
                    }

                    ActionStatus.DONE -> {
                        TextButton(onClick = onUndo) { Text("Undo") }
                    }

                    ActionStatus.DISCARDED, ActionStatus.UNDONE -> {
                        Unit
                    }
                }
            }
        }
    }
}

private fun statusLabel(status: ActionStatus): String =
    when (status) {
        ActionStatus.OPEN -> "Not saved yet"
        ActionStatus.DONE -> "Done"
        ActionStatus.DISCARDED -> "Discarded"
        ActionStatus.UNDONE -> "Undone"
    }
