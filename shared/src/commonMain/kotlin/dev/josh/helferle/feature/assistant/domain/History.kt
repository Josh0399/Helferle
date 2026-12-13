package dev.josh.helferle.feature.assistant.domain

/** Every request resends the chat so far, so only the newest part is sent to keep the cost low. */
const val MAX_HISTORY_MESSAGES = 10

/**
 * Returns the part of [history] to send: at most [maxMessages], oldest first.
 * [history] ends with the user's new message.
 */
fun trimHistory(
    history: List<LlmMessage.Chat>,
    maxMessages: Int = MAX_HISTORY_MESSAGES,
): List<LlmMessage.Chat> =
    history
        .takeLast(maxMessages)
        .dropWhile { it.role == LlmRole.ASSISTANT }
