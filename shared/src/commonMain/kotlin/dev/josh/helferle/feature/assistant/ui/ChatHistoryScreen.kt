package dev.josh.helferle.feature.assistant.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.EmptyState
import dev.josh.helferle.core.ui.SwipeToTrashBox
import dev.josh.helferle.feature.assistant.domain.ChatSummary
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.format.Padding
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private val DATE_FORMAT =
    LocalDate.Format {
        monthName(MonthNames.ENGLISH_ABBREVIATED)
        char(' ')
        day(Padding.NONE)
        chars(", ")
        year()
    }

/** Saved chats, the most recently used first. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatHistoryScreen(
    viewModel: ChatHistoryViewModel,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onChatDeleted: (String) -> Unit,
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val deleteWithUndo: (ChatSummary) -> Unit = { chat ->
        viewModel.delete(chat.id)
        scope.launch {
            // Only the newest delete can be undone, so a second swipe does not queue behind the first.
            snackbarHostState.currentSnackbarData?.dismiss()
            val result =
                snackbarHostState.showSnackbar(
                    message = "\"${chat.title}\" deleted",
                    actionLabel = "Undo",
                    duration = SnackbarDuration.Long,
                )
            if (result == SnackbarResult.ActionPerformed) viewModel.restore(chat.id)
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Chats") }, navigationIcon = { BackButton(onBack) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val loaded = chats ?: return@Box
            if (loaded.isEmpty()) {
                EmptyState(title = "No chats yet", text = "Your chats are saved here.")
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(loaded, key = { it.id }) { chat ->
                        SwipeToTrashBox(
                            onDelete = {
                                onChatDeleted(chat.id)
                                deleteWithUndo(chat)
                            },
                            modifier = Modifier.animateItem(),
                        ) {
                            ListItem(
                                modifier = Modifier.clickable { onOpenChat(chat.id) },
                                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                                supportingContent = { Text(dateLabel(chat.lastMessageAt)) },
                            ) {
                                Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun dateLabel(millis: Long): String =
    Instant
        .fromEpochMilliseconds(millis)
        .toLocalDateTime(TimeZone.currentSystemDefault())
        .date
        .let { DATE_FORMAT.format(it) }
