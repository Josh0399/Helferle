package dev.josh.helferle.feature.assistant.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.FanMenu
import dev.josh.helferle.core.ui.FanMenuItem
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import dev.josh.helferle.feature.assistant.domain.openCardsOfLastAnswer
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.ic_history
import helferle.shared.generated.resources.ic_new_chat
import helferle.shared.generated.resources.ic_send
import helferle.shared.generated.resources.ic_settings
import helferle.shared.generated.resources.ic_sparkle_off
import org.jetbrains.compose.resources.painterResource

/** The chat input grows up to this many lines, then scrolls. */
private const val CHAT_INPUT_MAX_LINES = 5

/** What the buttons on a card do, by message id. */
private class CardActions(
    val confirm: (String) -> Unit,
    val discard: (String) -> Unit,
    val undo: (String) -> Unit,
)

/** Start screen: a chat-style prompt (stub for now) and the tool menu in the bottom right corner. */
@Composable
fun StartScreen(
    viewModel: AssistantViewModel,
    menuItems: List<FanMenuItem>,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Box(modifier = Modifier.fillMaxSize()) {
        StartContent(
            state = state,
            draft = viewModel.draft,
            onDraftChange = { viewModel.draft = it },
            onSend = viewModel::send,
            onNewChat = viewModel::newChat,
            cardActions = CardActions(viewModel::confirmAction, viewModel::discardAction, viewModel::undoAction),
            onConfirmAll = { viewModel.confirmAll() },
            onOpenHistory = onOpenHistory,
            onOpenSettings = onOpenSettings,
        )
        FanMenu(items = menuItems)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StartContent(
    state: ChatState,
    draft: String,
    onDraftChange: (String) -> Unit,
    onSend: (String) -> Unit,
    onNewChat: () -> Unit,
    cardActions: CardActions,
    onConfirmAll: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val messages = state.messages
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Helferle") },
                actions = {
                    // Both are disabled while waiting, so a late answer cannot land in another chat.
                    IconButton(onClick = onNewChat, enabled = !state.waiting && messages.isNotEmpty()) {
                        Icon(painter = painterResource(Res.drawable.ic_new_chat), contentDescription = "New chat")
                    }
                    IconButton(onClick = onOpenHistory, enabled = !state.waiting) {
                        Icon(painter = painterResource(Res.drawable.ic_history), contentDescription = "Chat history")
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(painter = painterResource(Res.drawable.ic_settings), contentDescription = "Settings")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
                    .imePadding(),
        ) {
            if (messages.isEmpty()) {
                Greeting(modifier = Modifier.weight(1f))
            } else {
                MessageList(messages = messages, cardActions = cardActions, modifier = Modifier.weight(1f))
            }
            val openCards = openCardsOfLastAnswer(messages).size
            if (openCards > 1) {
                Button(onClick = onConfirmAll, modifier = Modifier.align(Alignment.End).padding(horizontal = 16.dp)) {
                    Text("Confirm all ($openCards)")
                }
            }
            if (state.waiting) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp))
            }
            ChatInput(
                text = draft,
                onTextChange = onDraftChange,
                onSend = onSend,
                canSend = !state.waiting,
                // Leaves room on the right for the menu button, which sits on the same line.
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 88.dp, top = 8.dp, bottom = 16.dp),
            )
        }
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    cardActions: CardActions,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(messages, key = { it.id }) { message ->
            val card = message.card
            if (card == null) {
                MessageBubble(message)
            } else {
                ActionCardBubble(
                    summary = message.text,
                    card = card,
                    onConfirm = { cardActions.confirm(message.id) },
                    onDiscard = { cardActions.discard(message.id) },
                    onUndo = { cardActions.undo(message.id) },
                )
            }
        }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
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
            modifier = Modifier.widthIn(max = 280.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text(text = message.text, style = MaterialTheme.typography.bodyLarge)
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
private fun ChatInput(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: (String) -> Unit,
    canSend: Boolean,
    modifier: Modifier = Modifier,
) {
    val send = {
        onSend(text)
        onTextChange("")
    }
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    // The draft can change from outside (cleared after sending); the field then follows it.
    val value = if (field.text == text) field else TextFieldValue(text, TextRange(text.length))
    var focused by remember { mutableStateOf(false) }
    // Runs after the tap that gave focus has placed its cursor, so the end position wins.
    // Later taps keep the cursor where the finger is.
    LaunchedEffect(focused) {
        if (focused) field = field.copy(selection = TextRange(field.text.length))
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TextField(
            value = value,
            onValueChange = {
                field = it
                onTextChange(it.text)
            },
            placeholder = { Text("Ask Helferle") },
            maxLines = CHAT_INPUT_MAX_LINES,
            // A filled pill without the underline, in the same colour as the answer bubbles.
            shape = MaterialTheme.shapes.extraLarge,
            colors =
                TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            keyboardOptions =
                KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send,
                ),
            keyboardActions = KeyboardActions(onSend = { if (canSend && text.isNotBlank()) send() }),
            modifier = Modifier.weight(1f).onFocusChanged { focused = it.isFocused },
        )
        FilledIconButton(
            onClick = send,
            enabled = canSend && text.isNotBlank(),
            // Centres the button on a one-line field and keeps it at the bottom when the field grows.
            modifier = Modifier.padding(bottom = 8.dp),
        ) {
            Icon(painter = painterResource(Res.drawable.ic_send), contentDescription = "Send")
        }
    }
}

@Composable
private fun Greeting(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Hi, what can I help with?", style = MaterialTheme.typography.titleLarge)
            Text(
                text = "Open a tool with the + button.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}
