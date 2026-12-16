package dev.josh.helferle.feature.assistant

import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.feature.assistant.data.ClaudeProvider
import dev.josh.helferle.feature.assistant.data.failureKind
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.LlmRole
import dev.josh.helferle.feature.assistant.domain.ToolResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

private const val OK_BODY =
    """{"content":[{"type":"thinking","thinking":""},{"type":"text","text":"Hello"}],"stop_reason":"end_turn"}"""

class ClaudeProviderTest {
    private val history = LlmRequest("system", listOf(LlmMessage.Chat(LlmRole.USER, "hi")))
    private var sent: HttpRequestData? = null

    private fun provider(
        body: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        key: String? = "test-key",
    ) = ClaudeProvider(
        apiKey = { key },
        client =
            HttpClient(
                MockEngine { request ->
                    sent = request
                    respond(body, status)
                },
            ),
    )

    @Test
    fun sendsKeyVersionModelAndMessages() =
        runTest {
            val result = provider(OK_BODY).reply(history)

            assertEquals("Hello", (result as LlmResult.Success).text)
            assertEquals(emptyList(), result.toolCalls)
            val request = sent!!
            assertEquals("test-key", request.headers["x-api-key"])
            assertEquals("2026-10-21", request.headers["anthropic-version"])
            val body = request.body.toByteArray().decodeToString()
            assertContains(body, """"model":"claude-haiku-5-5"""")
            assertContains(body, """{"role":"user","content":"hi"}""")
        }

    @Test
    fun readsToolCallsAndSendsTheTurnBackUnchanged() =
        runTest {
            val body =
                """{"content":[{"type":"thinking","thinking":"","signature":"sig"},""" +
                    """{"type":"tool_use","id":"t1","name":"todo_list","input":{"status":"all"}}],""" +
                    """"stop_reason":"tool_use"}"""
            val provider = provider(body)
            val tool = ToolSpec("todo_list", "Lists todos", JsonObject(emptyMap()))
            val first = provider.reply(history.copy(tools = listOf(tool))) as LlmResult.Success

            val call = first.toolCalls.single()
            assertEquals("todo_list", call.name)
            assertContains(sent!!.body.toByteArray().decodeToString(), """"strict":true""")

            val results = LlmMessage.ToolResults(listOf(ToolResult(call.id, "none", isError = true)))
            provider.reply(history.copy(messages = history.messages + first.turn!! + results))

            val next = sent!!.body.toByteArray().decodeToString()
            assertContains(next, """{"type":"thinking","thinking":"","signature":"sig"}""")
            assertContains(
                next,
                """{"role":"user","content":[{"type":"tool_result","tool_use_id":"t1","content":"none","is_error":true}]}""",
            )
        }

    @Test
    fun deferredToolsAndLoadedToolsAreSentAsTheApiExpects() =
        runTest {
            val provider = provider(OK_BODY)
            val tool = ToolSpec("workout_notes", "Notes", JsonObject(emptyMap()), strict = false, deferred = true)
            val loaded = ToolResult("t1", "", loadedTools = listOf("workout_notes"))
            val messages = history.messages + LlmMessage.ToolResults(listOf(loaded))

            provider.reply(history.copy(messages = messages, tools = listOf(tool)))

            val body = sent!!.body.toByteArray().decodeToString()
            assertContains(body, """"defer_loading":true""")
            assertFalse(body.contains(""""strict""""))
            assertContains(body, """"content":[{"type":"tool_reference","tool_name":"workout_notes"}]""")
        }

    @Test
    fun aForcedToolIsSentAsToolChoice() =
        runTest {
            val tool = ToolSpec("sort_lines", "Sorts", JsonObject(emptyMap()))

            provider(OK_BODY).reply(history.copy(tools = listOf(tool), forceTool = "sort_lines"))
            assertContains(
                sent!!.body.toByteArray().decodeToString(),
                """"tool_choice":{"type":"tool","name":"sort_lines"}""",
            )

            provider(OK_BODY).reply(history)
            assertFalse(
                sent!!
                    .body
                    .toByteArray()
                    .decodeToString()
                    .contains("tool_choice"),
            )
        }

    @Test
    fun picturesAreSentAsBase64ImagesBeforeTheText() =
        runTest {
            val pictures = LlmMessage.Pictures(listOf(byteArrayOf(1, 2, 3)), "read this")

            provider(OK_BODY).reply(history.copy(messages = listOf(pictures), maxTokens = 16_000))

            val body = sent!!.body.toByteArray().decodeToString()
            assertContains(body, """"max_tokens":16000""")
            assertContains(
                body,
                """"content":[{"type":"image","source":{"type":"base64","media_type":"image/jpeg","data":"AQID"}},""" +
                    """{"type":"text","text":"read this"}]""",
            )
        }

    @Test
    fun withoutKeyNothingIsSent() =
        runTest {
            val result = provider(OK_BODY, key = null).reply(history)

            assertEquals(LlmResult.Failure(LlmFailure.NO_KEY), result)
            assertEquals(null, sent)
        }

    @Test
    fun refusalIsReportedAsRefused() =
        runTest {
            val result = provider("""{"content":[],"stop_reason":"refusal"}""").reply(history)

            assertEquals(LlmResult.Failure(LlmFailure.REFUSED), result)
        }

    @Test
    fun errorAnswerKeepsTheApiMessage() =
        runTest {
            val body = """{"type":"error","error":{"type":"authentication_error","message":"invalid x-api-key"}}"""
            val result = provider(body, HttpStatusCode.Unauthorized).reply(history)

            assertEquals(LlmResult.Failure(LlmFailure.UNAUTHORIZED, "invalid x-api-key"), result)
        }

    @Test
    fun mapsStatusCodes() {
        assertEquals(LlmFailure.UNAUTHORIZED, failureKind(401))
        assertEquals(LlmFailure.UNAUTHORIZED, failureKind(403))
        assertEquals(LlmFailure.RATE_LIMITED, failureKind(429))
        assertEquals(LlmFailure.OVERLOADED, failureKind(500))
        assertEquals(LlmFailure.OVERLOADED, failureKind(529))
        assertEquals(LlmFailure.OTHER, failureKind(400))
    }
}
