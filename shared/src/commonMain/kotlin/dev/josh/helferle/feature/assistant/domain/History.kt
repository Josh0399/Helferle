package dev.josh.helferle.feature.assistant.domain

/** Every request resends the chat so far, so only the newest part is sent to keep the cost low. */
const val MAX_HISTORY_TURNS = 10

/**
 * Returns the part of [history] to send: the last [maxTurns] turns, oldest first. A turn is a user
 * message and everything that answered it, so changes made by the AI never push messages out (ADR 0020).
 * [history] ends with the user's new message.
 */
fun trimHistory(
    history: List<LlmMessage.Chat>,
    maxTurns: Int = MAX_HISTORY_TURNS,
): List<LlmMessage.Chat> {
    val turnStarts = history.indices.filter { history[it].role == LlmRole.USER }
    val first = turnStarts.takeLast(maxTurns).firstOrNull() ?: return emptyList()
    return history.drop(first)
}
