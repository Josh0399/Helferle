package dev.josh.helferle.feature.assistant.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.LlmRole
import dev.josh.helferle.feature.assistant.domain.stubReply
import dev.josh.helferle.feature.assistant.domain.trimHistory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatMessage(
    val id: Int,
    val text: String,
    val fromUser: Boolean,
    /** False for messages that must never be sent to the model: local replies, errors, chat while AI is off. */
    val inHistory: Boolean = false,
)

data class ChatState(
    val messages: List<ChatMessage> = emptyList(),
    val waiting: Boolean = false,
)

/** Chat history lives only in memory for now. It is gone when the app process ends. */
class AssistantViewModel(
    private val llm: LlmProvider,
    private val settings: AiSettings,
) : ViewModel() {
    private val _state = MutableStateFlow(ChatState())
    val state: StateFlow<ChatState> = _state.asStateFlow()

    fun send(text: String) {
        if (text.isBlank() || _state.value.waiting) return
        val aiOn = settings.enabled
        add(text.trim(), fromUser = true, inHistory = aiOn)
        if (!aiOn) {
            add(stubReply(text), fromUser = false, inHistory = false)
            return
        }
        _state.update { it.copy(waiting = true) }
        val history =
            _state.value.messages
                .filter { it.inHistory }
                .map { LlmMessage(if (it.fromUser) LlmRole.USER else LlmRole.ASSISTANT, it.text) }
                .let { trimHistory(it) }
        viewModelScope.launch {
            when (val result = llm.reply(history)) {
                is LlmResult.Success -> add(result.text, fromUser = false, inHistory = true)
                is LlmResult.Failure -> add(failureText(result), fromUser = false, inHistory = false)
            }
            _state.update { it.copy(waiting = false) }
        }
    }

    private fun add(
        text: String,
        fromUser: Boolean,
        inHistory: Boolean,
    ) {
        _state.update {
            it.copy(messages = it.messages + ChatMessage(it.messages.size, text, fromUser, inHistory))
        }
    }

    private fun failureText(failure: LlmResult.Failure): String =
        when (failure.kind) {
            LlmFailure.NO_KEY -> "Add your API key in settings first."
            LlmFailure.UNAUTHORIZED -> "The API key was rejected. Check it in settings."
            LlmFailure.RATE_LIMITED -> "Too many requests. Try again in a moment."
            LlmFailure.OVERLOADED -> "Claude is busy or has a problem. Try again later."
            LlmFailure.NETWORK -> "No connection. Check your internet and try again."
            LlmFailure.REFUSED -> "Claude declined to answer this."
            LlmFailure.OTHER -> "Something went wrong." + failure.detail?.let { " ($it)" }.orEmpty()
        }
}
