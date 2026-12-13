package dev.josh.helferle.feature.assistant.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.assistant.domain.ChatSummary
import dev.josh.helferle.feature.assistant.domain.ChatUseCases
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class ChatHistoryViewModel(
    chats: ChatUseCases,
) : ViewModel() {
    /** Null while loading, so the empty state does not flash before the first result. */
    val chats: StateFlow<List<ChatSummary>?> =
        chats.observeChats().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
