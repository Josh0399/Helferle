package dev.josh.helferle.feature.assistant.domain

/** Where a message came from. Decides what is sent to the model and what the UI marks. */
enum class MessageOrigin(
    val code: String,
) {
    /** Typed or answered while AI was on. Only these are sent to the model. */
    AI("ai"),

    /** Typed or answered while AI was off. Never sent, and marked in the chat. */
    LOCAL("local"),

    /** An error text. Never sent. */
    ERROR("error"),
    ;

    companion object {
        /** An unknown code counts as LOCAL, so it is never sent by mistake. */
        fun fromCode(code: String): MessageOrigin = entries.firstOrNull { it.code == code } ?: LOCAL
    }
}

data class ChatMessage(
    val id: String,
    val text: String,
    val fromUser: Boolean,
    val origin: MessageOrigin,
)

/** One row in the chat history. */
data class ChatSummary(
    val id: String,
    val title: String,
    val lastMessageAt: Long,
)
