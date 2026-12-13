package dev.josh.helferle.feature.assistant.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.ChatUseCases
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.LlmRole
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import dev.josh.helferle.feature.assistant.domain.stubReply
import dev.josh.helferle.feature.assistant.domain.trimHistory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ChatState(
    val messages: List<ChatMessage> = emptyList(),
    val waiting: Boolean = false,
)

/** Shows one chat at a time. Every message is saved as soon as it is added. */
class AssistantViewModel(
    private val llm: LlmProvider,
    private val settings: AiSettings,
    private val chats: ChatUseCases,
    private val ids: IdGenerator = RandomIdGenerator,
) : ViewModel() {
    /** The chat on screen as it is stored. A null id means nothing is saved yet. */
    private class Conversation(
        var chatId: String? = null,
    ) {
        /** Saves one message at a time, in order, so the first one creates the chat only once. */
        val saving = Mutex()
    }

    private var conversation = Conversation()
    private val _state = MutableStateFlow(ChatState())
    val state: StateFlow<ChatState> = _state.asStateFlow()

    fun send(text: String) {
        if (text.isBlank() || _state.value.waiting) return
        val aiOn = settings.enabled
        val origin = if (aiOn) MessageOrigin.AI else MessageOrigin.LOCAL
        add(text.trim(), fromUser = true, origin = origin)
        if (!aiOn) {
            add(stubReply(text), fromUser = false, origin = origin)
            return
        }
        _state.update { it.copy(waiting = true) }
        val history =
            _state.value.messages
                .filter { it.origin == MessageOrigin.AI }
                .map { LlmMessage(if (it.fromUser) LlmRole.USER else LlmRole.ASSISTANT, it.text) }
                .let { trimHistory(it) }
        viewModelScope.launch {
            when (val result = llm.reply(history)) {
                is LlmResult.Success -> add(result.text, fromUser = false, origin = MessageOrigin.AI)
                is LlmResult.Failure -> add(failureText(result), fromUser = false, origin = MessageOrigin.ERROR)
            }
            _state.update { it.copy(waiting = false) }
        }
    }

    /** Leaves the current chat in the history. Ignored while an answer is loading. */
    fun newChat() {
        if (_state.value.waiting) return
        conversation = Conversation()
        _state.value = ChatState()
    }

    /** The history deleted this chat. If it is on screen, start a new one, so nothing is added to it. */
    fun chatDeleted(chatId: String) {
        if (conversation.chatId == chatId) newChat()
    }

    /** Shows a saved chat, so it can be continued. Ignored while an answer is loading. */
    fun openChat(chatId: String) {
        if (_state.value.waiting) return
        viewModelScope.launch {
            val messages = chats.loadMessages(chatId)
            conversation = Conversation(chatId)
            _state.value = ChatState(messages)
        }
    }

    private fun add(
        text: String,
        fromUser: Boolean,
        origin: MessageOrigin,
    ) {
        val message = ChatMessage(ids.newId(), text, fromUser, origin)
        _state.update { it.copy(messages = it.messages + message) }
        val target = conversation
        viewModelScope.launch {
            target.saving.withLock { target.chatId = chats.addMessage(target.chatId, message) }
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
