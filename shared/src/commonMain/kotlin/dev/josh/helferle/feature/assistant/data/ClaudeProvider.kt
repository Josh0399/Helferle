package dev.josh.helferle.feature.assistant.data

import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.LlmRole
import dev.josh.helferle.feature.assistant.domain.ToolCall
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

private const val URL = "https://api.anthropic.com/v1/messages"
private const val API_VERSION = "2026-10-21"
private const val MODEL = "claude-haiku-5-5"

// Thinking, tool calls and the visible text share this budget. A week of recipes needs far more than a chat reply.
private const val MAX_TOKENS = 16_000
private const val TIMEOUT_MILLIS = 180_000L

/**
 * Calls the Claude Messages API with plain HTTP, so Android and iOS share one implementation.
 * This is the only place that knows Claude's JSON.
 */
class ClaudeProvider(
    private val apiKey: () -> String?,
    client: HttpClient = HttpClient(),
) : LlmProvider {
    private val http =
        client.config {
            install(HttpTimeout) {
                requestTimeoutMillis = TIMEOUT_MILLIS
                socketTimeoutMillis = TIMEOUT_MILLIS
            }
        }
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun reply(request: LlmRequest): LlmResult {
        val key = apiKey() ?: return LlmResult.Failure(LlmFailure.NO_KEY)
        return try {
            val response =
                http.post(URL) {
                    request.timeoutMillis?.let { millis ->
                        timeout {
                            requestTimeoutMillis = millis
                            socketTimeoutMillis = millis
                        }
                    }
                    header("x-api-key", key)
                    header("anthropic-version", API_VERSION)
                    contentType(ContentType.Application.Json)
                    setBody(requestBody(request).toString())
                }
            val body = response.bodyAsText()
            if (response.status.isSuccess()) {
                parseReply(body)
            } else {
                LlmResult.Failure(failureKind(response.status.value), errorMessage(body))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // No connection, DNS, TLS or timeout.
            LlmResult.Failure(LlmFailure.NETWORK)
        }
    }

    private fun requestBody(request: LlmRequest): JsonObject =
        buildJsonObject {
            put("model", MODEL)
            put("max_tokens", request.maxTokens ?: MAX_TOKENS)
            put("system", request.system)
            putJsonObject("output_config") { put("effort", request.effort.code) }
            if (request.tools.isNotEmpty()) {
                putJsonArray("tools") { request.tools.forEach { add(toolJson(it)) } }
            }
            request.forceTool?.let { name ->
                putJsonObject("tool_choice") {
                    put("type", "tool")
                    put("name", name)
                }
            }
            putJsonArray("messages") { request.messages.forEach { add(messageJson(it)) } }
        }

    private fun toolJson(tool: ToolSpec): JsonObject =
        buildJsonObject {
            put("name", tool.name)
            put("description", tool.description)
            put("input_schema", tool.inputSchema)
            if (tool.strict) put("strict", true)
            if (tool.deferred) put("defer_loading", true)
        }

    @OptIn(ExperimentalEncodingApi::class)
    private fun messageJson(message: LlmMessage): JsonObject =
        buildJsonObject {
            when (message) {
                is LlmMessage.Pictures -> {
                    put("role", "user")
                    putJsonArray("content") {
                        message.jpegs.forEach { jpeg ->
                            addJsonObject {
                                put("type", "image")
                                putJsonObject("source") {
                                    put("type", "base64")
                                    put("media_type", "image/jpeg")
                                    put("data", Base64.encode(jpeg))
                                }
                            }
                        }
                        addJsonObject {
                            put("type", "text")
                            put("text", message.text)
                        }
                    }
                }

                is LlmMessage.Chat -> {
                    put("role", if (message.role == LlmRole.USER) "user" else "assistant")
                    put("content", message.text)
                }

                // Sent back exactly as received, thinking blocks included.
                is LlmMessage.ModelTurn -> {
                    put("role", "assistant")
                    put("content", message.content)
                }

                is LlmMessage.ToolResults -> {
                    put("role", "user")
                    put(
                        "content",
                        buildJsonArray {
                            message.results.forEach { result ->
                                add(
                                    buildJsonObject {
                                        put("type", "tool_result")
                                        put("tool_use_id", result.callId)
                                        if (result.loadedTools.isEmpty()) {
                                            put("content", result.content)
                                        } else {
                                            putJsonArray("content") {
                                                result.loadedTools.forEach { name ->
                                                    addJsonObject {
                                                        put("type", "tool_reference")
                                                        put("tool_name", name)
                                                    }
                                                }
                                            }
                                        }
                                        if (result.isError) put("is_error", true)
                                    },
                                )
                            }
                        },
                    )
                }
            }
        }

    private fun parseReply(body: String): LlmResult {
        val response =
            runCatching { json.decodeFromString<MessagesResponse>(body) }.getOrNull()
                ?: return LlmResult.Failure(LlmFailure.OTHER, "Unreadable answer")
        if (response.stopReason == "refusal") return LlmResult.Failure(LlmFailure.REFUSED)
        val blocks = response.content.map { it.jsonObject }
        // Other block types (thinking) are skipped here, but stay in the turn.
        val text = blocks.filter { it.string("type") == "text" }.joinToString("") { it.string("text").orEmpty() }
        // A cut-off answer may hold half a tool call, so tools only count when the model finished them.
        val calls =
            if (response.stopReason == "tool_use") {
                blocks.filter { it.string("type") == "tool_use" }.map { block ->
                    ToolCall(
                        id = block.string("id").orEmpty(),
                        name = block.string("name").orEmpty(),
                        input = block["input"] as? JsonObject ?: JsonObject(emptyMap()),
                    )
                }
            } else {
                emptyList()
            }
        if (response.stopReason == "max_tokens" && text.isBlank()) return LlmResult.Failure(LlmFailure.TOO_LONG)
        val cutOff = response.stopReason == "max_tokens"
        return LlmResult.Success(
            text = if (cutOff) "$text …" else text,
            toolCalls = calls,
            turn = LlmMessage.ModelTurn(response.content),
        )
    }

    private fun JsonObject.string(name: String): String? = (this[name] as? JsonPrimitive)?.jsonPrimitive?.contentOrNull

    private fun errorMessage(body: String): String? =
        runCatching {
            json.decodeFromString<ErrorResponse>(body).error.message
        }.getOrNull()
}

/**
 * Maps an HTTP error status of the API to a kind the UI can explain.
 * Only called for non-2xx answers.
 */
internal fun failureKind(status: Int): LlmFailure =
    when (status) {
        400 -> LlmFailure.OTHER
        401 -> LlmFailure.UNAUTHORIZED
        403 -> LlmFailure.UNAUTHORIZED
        429 -> LlmFailure.RATE_LIMITED
        500 -> LlmFailure.OVERLOADED
        529 -> LlmFailure.OVERLOADED
        else -> LlmFailure.OTHER
    }

@Serializable
private data class MessagesResponse(
    val content: JsonArray,
    @SerialName("stop_reason") val stopReason: String? = null,
)

@Serializable
private data class ErrorResponse(
    val error: ApiError,
)

@Serializable
private data class ApiError(
    val message: String,
)
