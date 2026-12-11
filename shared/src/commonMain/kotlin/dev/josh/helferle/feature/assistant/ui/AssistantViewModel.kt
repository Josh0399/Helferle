package dev.josh.helferle.feature.assistant.ui

import androidx.lifecycle.ViewModel
import dev.josh.helferle.feature.assistant.domain.stubReply
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ChatMessage(
    val id: Int,
    val text: String,
    val fromUser: Boolean,
)

/** Chat history lives only in memory for now. It is gone when the app process ends. */
class AssistantViewModel : ViewModel() {
    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    fun send(text: String) {
        if (text.isBlank()) return
        _messages.update { current ->
            val next = current.size
            current +
                ChatMessage(id = next, text = text.trim(), fromUser = true) +
                ChatMessage(id = next + 1, text = stubReply(text), fromUser = false)
        }
    }
}
