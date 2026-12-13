package dev.josh.helferle.feature.assistant

import dev.josh.helferle.core.ai.ActionHandler
import dev.josh.helferle.core.ai.AgentAction
import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.feature.assistant.domain.ActionDecision
import dev.josh.helferle.feature.assistant.domain.ActionStatus
import dev.josh.helferle.feature.assistant.domain.AgentRunner
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.MAX_ACTIONS_PER_TURN
import dev.josh.helferle.feature.assistant.domain.MAX_TOOL_ROUNDS
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import dev.josh.helferle.feature.assistant.domain.ToolCall
import dev.josh.helferle.feature.assistant.domain.decideAction
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class Settings(
    override var autoMode: Boolean = false,
    override var dataAccess: Boolean = true,
) : AiSettings {
    override var enabled = true
    override var apiKey: String? = "key"
}

/** Answers with [replies] in order and then keeps repeating the last one. */
private class ScriptedProvider(
    private vararg val replies: LlmResult,
) : LlmProvider {
    val requests = mutableListOf<LlmRequest>()

    override suspend fun reply(request: LlmRequest): LlmResult {
        requests += request
        return replies[minOf(requests.size, replies.size) - 1]
    }

    fun lastToolResults() =
        requests
            .last()
            .messages
            .filterIsInstance<LlmMessage.ToolResults>()
            .last()
            .results
}

private fun calls(vararg names: String) =
    LlmResult.Success(
        text = "",
        toolCalls = names.mapIndexed { index, name -> ToolCall("id$index", name, JsonObject(emptyMap())) },
        turn = LlmMessage.ModelTurn(JsonArray(emptyList())),
    )

private val answer = LlmResult.Success("answer")

private class FakeTool(
    name: String,
    private val outcome: ToolOutcome,
) : AgentTool {
    override val spec = ToolSpec(name, name, JsonObject(emptyMap()))

    override suspend fun run(input: JsonObject) = outcome
}

private class CountingHandler : ActionHandler {
    override val type = "change"
    var applied = 0

    override suspend fun apply(payload: JsonObject): JsonObject {
        applied++
        return JsonObject(emptyMap())
    }

    override suspend fun undo(
        payload: JsonObject,
        undoData: JsonObject,
    ) = Unit
}

class AgentRunnerTest {
    private val handler = CountingHandler()
    private val toolbox =
        AgentToolbox(
            tools =
                listOf(
                    FakeTool("read", ToolOutcome.Data(JsonPrimitive("data"))),
                    FakeTool("add", action(destructive = false)),
                    FakeTool("delete", action(destructive = true)),
                ),
            handlers = listOf(handler),
        )

    private fun action(destructive: Boolean) =
        ToolOutcome.Action(AgentAction("change", JsonObject(emptyMap()), "Change", destructive))

    private suspend fun run(
        provider: ScriptedProvider,
        settings: Settings = Settings(),
    ) = AgentRunner(provider, toolbox, settings) { LocalDateTime(2026, 12, 13, 9, 0) }
        .run(listOf(ChatMessage("1", "hello", true, MessageOrigin.AI)))

    @Test
    fun policy() {
        assertEquals(ActionDecision.PROPOSE, decideAction(autoMode = false, destructive = false, actionsSoFar = 0))
        assertEquals(ActionDecision.APPLY, decideAction(autoMode = true, destructive = false, actionsSoFar = 0))
        assertEquals(ActionDecision.PROPOSE, decideAction(autoMode = true, destructive = true, actionsSoFar = 0))
        val full = MAX_ACTIONS_PER_TURN
        assertEquals(ActionDecision.APPLY, decideAction(autoMode = true, destructive = false, actionsSoFar = full - 1))
        assertEquals(ActionDecision.REJECT, decideAction(autoMode = true, destructive = false, actionsSoFar = full))
        assertEquals(ActionDecision.REJECT, decideAction(autoMode = false, destructive = true, actionsSoFar = full))
    }

    @Test
    fun readsThenAnswers() =
        runTest {
            val provider = ScriptedProvider(calls("read"), answer)

            val turn = run(provider)

            assertEquals("answer", turn.text)
            assertEquals("\"data\"", provider.lastToolResults().single().content)
        }

    @Test
    fun withoutAutoModeAChangeIsOnlyProposed() =
        runTest {
            val turn = run(ScriptedProvider(calls("add"), answer))

            assertEquals(ActionStatus.OPEN, turn.cards.single().status)
            assertEquals(0, handler.applied)
        }

    @Test
    fun autoModeAppliesAChangeButNotADelete() =
        runTest {
            val turn = run(ScriptedProvider(calls("add", "delete"), answer), Settings(autoMode = true))

            assertEquals(listOf(ActionStatus.DONE, ActionStatus.OPEN), turn.cards.map { it.status })
            assertEquals(1, handler.applied)
        }

    @Test
    fun tooManyChangesAreRejected() =
        runTest {
            val names = Array(MAX_ACTIONS_PER_TURN + 1) { "add" }
            val provider = ScriptedProvider(calls(*names), answer)

            val turn = run(provider)

            assertEquals(MAX_ACTIONS_PER_TURN, turn.cards.size)
            assertTrue(provider.lastToolResults().last().isError)
        }

    @Test
    fun unknownToolIsAnError() =
        runTest {
            val provider = ScriptedProvider(calls("nope"), answer)

            run(provider)

            assertTrue(provider.lastToolResults().single().isError)
        }

    @Test
    fun theLoopIsBounded() =
        runTest {
            val provider = ScriptedProvider(calls("read"))

            val turn = run(provider)

            assertEquals(MAX_TOOL_ROUNDS + 1, provider.requests.size)
            assertTrue(turn.failure != null)
        }

    @Test
    fun withoutAccessNoToolsAreOffered() =
        runTest {
            val provider = ScriptedProvider(answer)

            run(provider, Settings(dataAccess = false))

            assertEquals(emptyList(), provider.requests.single().tools)
        }
}
