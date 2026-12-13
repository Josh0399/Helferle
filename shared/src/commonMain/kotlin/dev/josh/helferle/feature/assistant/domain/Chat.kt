package dev.josh.helferle.feature.assistant.domain

import dev.josh.helferle.core.ai.AgentAction
import kotlinx.serialization.json.JsonObject

/** Where a message came from. Decides what is sent to the model and what the UI marks. */
enum class MessageOrigin(
    val code: String,
) {
    /** Typed or answered while AI was on. Sent to the model. */
    AI("ai"),

    /** Typed or answered while AI was off. Never sent, and marked in the chat. */
    LOCAL("local"),

    /** An error text. Never sent. */
    ERROR("error"),

    /** A card for a change the AI asked for. Sent as one line, only while data access is on. */
    ACTION("action"),
    ;

    companion object {
        /** An unknown code counts as LOCAL, so it is never sent by mistake. */
        fun fromCode(code: String): MessageOrigin = entries.firstOrNull { it.code == code } ?: LOCAL
    }
}

enum class ActionStatus(
    /** How the model is told about the state. */
    val code: String,
) {
    OPEN("waiting for the user"),
    DONE("done"),
    DISCARDED("discarded"),
    UNDONE("undone"),
}

/** The stored state of a change. The summary is the text of its message. */
data class ActionCard(
    val type: String,
    val payload: JsonObject,
    val status: ActionStatus,
    /** Set once the change was applied. */
    val undoData: JsonObject? = null,
    /** Only used to create the message; empty for loaded cards. */
    val summary: String = "",
) {
    constructor(action: AgentAction, status: ActionStatus, undoData: JsonObject? = null) :
        this(action.type, action.payload, status, undoData, action.summary)
}

data class ChatMessage(
    val id: String,
    val text: String,
    val fromUser: Boolean,
    val origin: MessageOrigin,
    val card: ActionCard? = null,
)

/** One row in the chat history. */
data class ChatSummary(
    val id: String,
    val title: String,
    val lastMessageAt: Long,
)

/** The cards of the latest answer that still wait for the user. Older ones are left alone. */
fun openCardsOfLastAnswer(messages: List<ChatMessage>): List<ChatMessage> =
    messages
        .takeLastWhile { !it.fromUser }
        .filter { it.card?.status == ActionStatus.OPEN }
