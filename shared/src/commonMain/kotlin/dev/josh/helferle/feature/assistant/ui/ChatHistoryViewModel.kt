package dev.josh.helferle.feature.assistant.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.assistant.domain.ChatSummary
import dev.josh.helferle.feature.assistant.domain.ChatUseCases
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatHistoryViewModel(
    private val useCases: ChatUseCases,
) : ViewModel() {
    /** Null while loading, so the empty state does not flash before the first result. */
    val chats: StateFlow<List<ChatSummary>?> =
        useCases.observeChats().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(chatId: String) {
        viewModelScope.launch { useCases.deleteChat(chatId) }
    }

    fun restore(chatId: String) {
        viewModelScope.launch { useCases.restoreChat(chatId) }
    }
}
