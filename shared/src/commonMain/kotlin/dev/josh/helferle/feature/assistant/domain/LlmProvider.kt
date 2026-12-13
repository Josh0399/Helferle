package dev.josh.helferle.feature.assistant.domain

enum class LlmRole { USER, ASSISTANT }

data class LlmMessage(
    val role: LlmRole,
    val text: String,
)

enum class LlmFailure { NO_KEY, UNAUTHORIZED, RATE_LIMITED, OVERLOADED, NETWORK, REFUSED, OTHER }

sealed interface LlmResult {
    data class Success(
        val text: String,
    ) : LlmResult

    data class Failure(
        val kind: LlmFailure,
        /** The provider's own error text, if it sent one. */
        val detail: String? = null,
    ) : LlmResult
}

/** A chat model. Other providers can be added without touching callers (ADR 0015). */
interface LlmProvider {
    suspend fun reply(history: List<LlmMessage>): LlmResult
}
