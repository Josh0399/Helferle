package dev.josh.helferle.feature.assistant.domain

import dev.josh.helferle.core.ai.ToolSpec
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

enum class LlmRole { USER, ASSISTANT }

/** One entry of a model request, independent of the provider. */
sealed interface LlmMessage {
    data class Chat(
        val role: LlmRole,
        val text: String,
    ) : LlmMessage

    /** A user message with JPEG pictures and a text behind them. */
    class Pictures(
        val jpegs: List<ByteArray>,
        val text: String,
    ) : LlmMessage

    /**
     * The model's answer exactly as the provider sent it. It must be sent back unchanged
     * with the tool results, and only the provider looks inside.
     */
    data class ModelTurn(
        val content: JsonArray,
    ) : LlmMessage

    /** The answers to all tool calls of the previous [ModelTurn]. */
    data class ToolResults(
        val results: List<ToolResult>,
    ) : LlmMessage
}

data class ToolCall(
    val id: String,
    val name: String,
    val input: JsonObject,
)

data class ToolResult(
    val callId: String,
    val content: String,
    val isError: Boolean = false,
    /** Names of deferred tools this result makes usable; [content] is not sent then. */
    val loadedTools: List<String> = emptyList(),
)

/** How much the model may think and do before it answers. More is slower and costs more. */
enum class LlmEffort(
    val code: String,
) {
    LOW("low"),
    MEDIUM("medium"),
}

data class LlmRequest(
    val system: String,
    val messages: List<LlmMessage>,
    val tools: List<ToolSpec> = emptyList(),
    /** The name of a tool the model must call, for one-shot jobs that want structured data back. */
    val forceTool: String? = null,
    /** For jobs with a long answer. Null means the provider's default. */
    val maxTokens: Int? = null,
    /** For jobs that take longer than a chat message. Null means the provider's default. */
    val timeoutMillis: Long? = null,
    val effort: LlmEffort = LlmEffort.LOW,
)

enum class LlmFailure {
    NO_KEY,
    UNAUTHORIZED,
    RATE_LIMITED,
    OVERLOADED,
    NETWORK,
    REFUSED,
    TOO_LONG,
    TOO_MANY_STEPS,
    OTHER,
}

sealed interface LlmResult {
    data class Success(
        val text: String,
        val toolCalls: List<ToolCall> = emptyList(),
        val turn: LlmMessage.ModelTurn? = null,
    ) : LlmResult

    data class Failure(
        val kind: LlmFailure,
        /** The provider's own error text, if it sent one. */
        val detail: String? = null,
    ) : LlmResult
}

/** A chat model. Other providers can be added without touching callers (ADR 0015). */
interface LlmProvider {
    suspend fun reply(request: LlmRequest): LlmResult
}
