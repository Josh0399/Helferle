package dev.josh.helferle.feature.assistant.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.rememberMarkdownState
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_sparkle_off
import org.jetbrains.compose.resources.painterResource

/** One chat message. Answers are shown as rendered Markdown; a long press copies the source text. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageBubble(
    message: ChatMessage,
    onCopy: (String) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (message.fromUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color =
                if (message.fromUser) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
            // Answers get more room, for lists, code and tables.
            modifier = Modifier.widthIn(max = if (message.fromUser) 280.dp else 340.dp),
        ) {
            Column(
                modifier =
                    Modifier
                        .combinedClickable(
                            onClick = {},
                            onLongClickLabel = "Copy message",
                            onLongClick = { onCopy(message.text) },
                        ).padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.End,
            ) {
                if (message.fromUser) {
                    Text(text = message.text, style = MaterialTheme.typography.bodyLarge)
                } else {
                    Answer(message.text)
                }
                if (message.origin == MessageOrigin.LOCAL) {
                    Icon(
                        painter = painterResource(Res.drawable.ic_sparkle_off),
                        contentDescription = "Sent while AI was off",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Answer(text: String) {
    val type = MaterialTheme.typography
    // Parsed at once: an empty first frame would make the list scroll to the wrong place.
    val markdown = rememberMarkdownState(content = text, immediate = true)
    Markdown(
        markdownState = markdown,
        modifier = Modifier,
        colors = markdownColor(text = MaterialTheme.colorScheme.onSurface),
        // The library's headings are page sized; in a bubble they stay close to the body text.
        typography =
            markdownTypography(
                h1 = type.titleLarge,
                h2 = type.titleLarge,
                h3 = type.titleMedium,
                h4 = type.titleMedium,
                h5 = type.titleSmall,
                h6 = type.titleSmall,
            ),
    )
}
