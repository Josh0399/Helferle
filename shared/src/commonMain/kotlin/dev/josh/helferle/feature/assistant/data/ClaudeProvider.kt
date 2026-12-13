package dev.josh.helferle.feature.assistant.data

import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.LlmRole
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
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

private const val URL = "https://api.anthropic.com/v1/messages"
private const val API_VERSION = "2026-10-21"
private const val MODEL = "claude-haiku-5-5"
private const val MAX_TOKENS = 4096
private const val TIMEOUT_MILLIS = 60_000L
private const val SYSTEM_PROMPT =
    "You are Helferle, a private personal assistant inside a phone app. Answer briefly, in the " +
        "user's language. You cannot read or change the user's todos, lists or other data yet."

/** Calls the Claude Messages API with plain HTTP, so Android and iOS share one implementation. */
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

    override suspend fun reply(history: List<LlmMessage>): LlmResult {
        val key = apiKey() ?: return LlmResult.Failure(LlmFailure.NO_KEY)
        val request =
            MessagesRequest(
                model = MODEL,
                maxTokens = MAX_TOKENS,
                system = SYSTEM_PROMPT,
                outputConfig = OutputConfig(effort = "low"),
                messages = history.map { ApiMessage(it.role.apiName, it.text) },
            )
        return try {
            val response =
                http.post(URL) {
                    header("x-api-key", key)
                    header("anthropic-version", API_VERSION)
                    contentType(ContentType.Application.Json)
                    setBody(json.encodeToString(request))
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

    private fun parseReply(body: String): LlmResult {
        val response =
            runCatching { json.decodeFromString<MessagesResponse>(body) }.getOrNull()
                ?: return LlmResult.Failure(LlmFailure.OTHER, "Unreadable answer")
        if (response.stopReason == "refusal") return LlmResult.Failure(LlmFailure.REFUSED)
        // Other block types (thinking) are skipped.
        val text = response.content.filter { it.type == "text" }.joinToString("") { it.text.orEmpty() }
        return when {
            text.isBlank() -> LlmResult.Failure(LlmFailure.OTHER, "Empty answer")
            response.stopReason == "max_tokens" -> LlmResult.Success("$text …")
            else -> LlmResult.Success(text)
        }
    }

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
    when (status)
    {
        400 -> LlmFailure.OTHER
        401 -> LlmFailure.UNAUTHORIZED
        403 -> LlmFailure.UNAUTHORIZED
        429 -> LlmFailure.RATE_LIMITED
        500 -> LlmFailure.OVERLOADED
        529 -> LlmFailure.OVERLOADED
        else -> LlmFailure.OTHER
    }

private val LlmRole.apiName: String
    get() =
        when (this) {
            LlmRole.USER -> "user"
            LlmRole.ASSISTANT -> "assistant"
        }

@Serializable
private data class MessagesRequest(
    val model: String,
    @SerialName("max_tokens") val maxTokens: Int,
    val system: String,
    @SerialName("output_config") val outputConfig: OutputConfig,
    val messages: List<ApiMessage>,
)

@Serializable
private data class OutputConfig(
    val effort: String,
)

@Serializable
private data class ApiMessage(
    val role: String,
    val content: String,
)

@Serializable
private data class MessagesResponse(
    val content: List<ContentBlock>,
    @SerialName("stop_reason") val stopReason: String? = null,
)

@Serializable
private data class ContentBlock(
    val type: String,
    val text: String? = null,
)

@Serializable
private data class ErrorResponse(
    val error: ApiError,
)

@Serializable
private data class ApiError(
    val message: String,
)
