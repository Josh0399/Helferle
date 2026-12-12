package dev.josh.helferle.feature.assistant.domain

/** Every request resends the chat so far, so only the newest part is sent to keep the cost low. */
const val MAX_HISTORY_MESSAGES = 10

/**
 * Returns the part of [history] to send: at most [maxMessages], oldest first.
 * [history] ends with the user's new message.
 */
fun trimHistory(
    history: List<LlmMessage>,
    maxMessages: Int = MAX_HISTORY_MESSAGES,
): List<LlmMessage> {
    if (history.size < maxMessages) {
        return history
    }
    val result = history.subList(history.size - maxMessages, history.size).toMutableList()
    if (result[0].role == LlmRole.ASSISTANT) {
        result.removeAt(0)
    }
    return result
}
