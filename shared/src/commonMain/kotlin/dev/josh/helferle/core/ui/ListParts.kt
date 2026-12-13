package dev.josh.helferle.core.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_add
import helferle.shared.generated.resources.ic_delete
import helferle.shared.generated.resources.ic_expand_less
import helferle.shared.generated.resources.ic_expand_more
import org.jetbrains.compose.resources.painterResource

// Small building blocks shared by the list screens (todo, shopping).

/**
 * One-line input with an add button. Blank input is ignored; the field clears after adding.
 * [suggestions] for the typed text show as chips below; tapping one adds it.
 */
@Composable
fun QuickAddField(
    placeholder: String,
    onAdd: (String) -> Unit,
    modifier: Modifier = Modifier,
    suggestions: (String) -> List<String> = { emptyList() },
) {
    var text by rememberSaveable { mutableStateOf("") }
    val submit = { value: String ->
        onAdd(value)
        text = ""
    }
    Column(modifier = modifier) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text(placeholder) },
            singleLine = true,
            shape = MaterialTheme.shapes.extraLarge,
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) submit(text) }),
            trailingIcon = {
                IconButton(onClick = { submit(text) }, enabled = text.isNotBlank()) {
                    Icon(painter = painterResource(Res.drawable.ic_add), contentDescription = placeholder)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        val matches = suggestions(text)
        if (matches.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                matches.forEach { match ->
                    SuggestionChip(onClick = { submit(match) }, label = { Text(match) })
                }
            }
        }
    }
}

/** Top bar trash icon with a count badge. */
@Composable
fun TrashButton(
    count: Int,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (count > 0) Badge { Text("$count") } }) {
            Icon(painter = painterResource(Res.drawable.ic_delete), contentDescription = "Trash")
        }
    }
}

/** Header of a section that can be folded away, for example "Completed (3)". */
@Composable
fun CollapsibleHeader(
    text: String,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Icon(
            painter = painterResource(if (expanded) Res.drawable.ic_expand_less else Res.drawable.ic_expand_more),
            contentDescription = if (expanded) "Hide $text" else "Show $text",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun EmptyState(
    title: String,
    text: String,
) {
    CenteredBox {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
fun CenteredBox(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        content()
    }
}
