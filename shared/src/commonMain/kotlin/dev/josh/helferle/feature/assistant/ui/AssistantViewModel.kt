package dev.josh.helferle.feature.assistant.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.core.background.BackgroundWork
import dev.josh.helferle.core.background.during
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.feature.assistant.domain.ActionCard
import dev.josh.helferle.feature.assistant.domain.ActionUseCases
import dev.josh.helferle.feature.assistant.domain.AgentRunner
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.ChatUseCases
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import dev.josh.helferle.feature.assistant.domain.openCardsOfLastAnswer
import dev.josh.helferle.feature.assistant.domain.stubReply
import kotlinx.coroutines.CancellationException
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
    private val agent: AgentRunner,
    private val settings: AiSettings,
    private val chats: ChatUseCases,
    private val actions: ActionUseCases,
    private val ids: IdGenerator = RandomIdGenerator,
    /** Keeps the app awake while an answer loads, so leaving the app does not cut the connection (ADR 0038). */
    private val background: BackgroundWork = BackgroundWork.None,
) : ViewModel() {
    /** The chat on screen as it is stored. A null id means nothing is saved yet. */
    private class Conversation(
        var chatId: String? = null,
    ) {
        /** One write at a time, in order, so the first message creates the chat only once. */
        val saving = Mutex()
    }

    private var conversation = Conversation()
    private val _state = MutableStateFlow(ChatState())
    val state: StateFlow<ChatState> = _state.asStateFlow()

    /** What is typed but not sent. Kept here, because the screen's own state is lost on navigation. */
    var draft by mutableStateOf("")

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
        val history = _state.value.messages
        viewModelScope.launch {
            val turn = background.during { agent.run(history) }
            turn.cards.forEach { add(it.summary, fromUser = false, origin = MessageOrigin.ACTION, card = it) }
            turn.text?.let { add(it, fromUser = false, origin = MessageOrigin.AI) }
            turn.failure?.let { add(failureText(it), fromUser = false, origin = MessageOrigin.ERROR) }
            _state.update { it.copy(waiting = false) }
        }
    }

    fun confirmAction(messageId: String) = changeCard(messageId, actions::confirm)

    /** Confirms all open cards of the latest answer, one after the other. */
    fun confirmAll() = openCardsOfLastAnswer(_state.value.messages).forEach { confirmAction(it.id) }

    fun discardAction(messageId: String) = changeCard(messageId, actions::discard)

    fun undoAction(messageId: String) = changeCard(messageId, actions::undo)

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

    private fun changeCard(
        messageId: String,
        change: suspend (ChatMessage) -> ChatMessage,
    ) {
        val target = conversation
        viewModelScope.launch {
            target.saving.withLock {
                // Read inside the lock, so a second tap sees the new status.
                val message = _state.value.messages.firstOrNull { it.id == messageId } ?: return@withLock
                try {
                    val changed = change(message)
                    _state.update { state ->
                        state.copy(messages = state.messages.map { if (it.id == changed.id) changed else it })
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    add("That did not work. (${e.message})", fromUser = false, origin = MessageOrigin.ERROR)
                }
            }
        }
    }

    private fun add(
        text: String,
        fromUser: Boolean,
        origin: MessageOrigin,
        card: ActionCard? = null,
    ) {
        val message = ChatMessage(ids.newId(), text, fromUser, origin, card)
        _state.update { it.copy(messages = it.messages + message) }
        val target = conversation
        viewModelScope.launch {
            target.saving.withLock { target.chatId = chats.addMessage(target.chatId, message) }
        }
    }

    private fun failureText(failure: LlmResult.Failure): String =
        when (failure.kind) {
            LlmFailure.NO_KEY -> {
                "Add your API key in settings first."
            }

            LlmFailure.UNAUTHORIZED -> {
                "The API key was rejected. Check it in settings."
            }

            LlmFailure.RATE_LIMITED -> {
                "Too many requests. Try again in a moment."
            }

            LlmFailure.OVERLOADED -> {
                "Claude is busy or has a problem. Try again later."
            }

            LlmFailure.NETWORK -> {
                "No connection. Check your internet and try again."
            }

            LlmFailure.REFUSED -> {
                "Claude declined to answer this."
            }

            LlmFailure.TOO_LONG -> {
                "The answer got too long and was cut off. Ask for a bit less at once."
            }

            LlmFailure.TOO_MANY_STEPS -> {
                "This needed more steps than allowed. Ask for less, or raise the tool rounds in settings."
            }

            LlmFailure.OTHER -> {
                "Something went wrong." + failure.detail?.let { " ($it)" }.orEmpty()
            }
        }
}
