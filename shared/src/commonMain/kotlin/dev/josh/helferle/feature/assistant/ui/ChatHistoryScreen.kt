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
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.core.ui.EmptyState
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
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { TopAppBar(title = { Text("Chats") }, navigationIcon = { BackButton(onBack) }) },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            val loaded = chats ?: return@Box
            if (loaded.isEmpty()) {
                EmptyState(title = "No chats yet", text = "Your chats are saved here.")
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(loaded, key = { it.id }) { chat ->
                        ListItem(
                            modifier = Modifier.clickable { onOpenChat(chat.id) },
                            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                            supportingContent = { Text(dateLabel(chat.updatedAt)) },
                        ) {
                            Text(chat.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
