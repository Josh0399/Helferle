package dev.josh.helferle.feature.assistant

import dev.josh.helferle.core.ai.ActionHandler
import dev.josh.helferle.core.ai.AgentAction
import dev.josh.helferle.core.ai.AgentModule
import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.feature.assistant.domain.ActionCard
import dev.josh.helferle.feature.assistant.domain.ActionDecision
import dev.josh.helferle.feature.assistant.domain.ActionStatus
import dev.josh.helferle.feature.assistant.domain.AgentRunner
import dev.josh.helferle.feature.assistant.domain.AgentTurn
import dev.josh.helferle.feature.assistant.domain.AiSettings
import dev.josh.helferle.feature.assistant.domain.ChatMessage
import dev.josh.helferle.feature.assistant.domain.DEFAULT_MAX_ACTIONS
import dev.josh.helferle.feature.assistant.domain.LlmEffort
import dev.josh.helferle.feature.assistant.domain.LlmFailure
import dev.josh.helferle.feature.assistant.domain.LlmMessage
import dev.josh.helferle.feature.assistant.domain.LlmProvider
import dev.josh.helferle.feature.assistant.domain.LlmRequest
import dev.josh.helferle.feature.assistant.domain.LlmResult
import dev.josh.helferle.feature.assistant.domain.MessageOrigin
import dev.josh.helferle.feature.assistant.domain.ToolCall
import dev.josh.helferle.feature.assistant.domain.decideAction
import dev.josh.helferle.feature.assistant.domain.openCardsOfLastAnswer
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
    override var priceAccess = false
    override var workoutAccess = false
    override var cookbookAccess = false
    override var foodAccess = false
    override var labelAi = false
    override var recipeAi = false
    override var barcodeLookup = false
    override var enabled = true
    override var maxActions = 5
    override var maxToolRounds = 4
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
    private var access = true
    private val toolbox =
        AgentToolbox(
            listOf(
                AgentModule(
                    name = "things",
                    summary = "things",
                    tools =
                        listOf(
                            FakeTool("read", ToolOutcome.Data(JsonPrimitive("data"))),
                            FakeTool("add", action()),
                            FakeTool("delete", action()),
                        ),
                    handlers = listOf(handler),
                    allowed = { access },
                ),
            ),
        )

    private fun action() = ToolOutcome.Action(AgentAction("change", JsonObject(emptyMap()), "Change"))

    private suspend fun run(
        provider: ScriptedProvider,
        settings: Settings = Settings(),
    ): AgentTurn {
        access = settings.dataAccess
        return AgentRunner(provider, toolbox, settings) { LocalDateTime(2026, 12, 13, 9, 0) }
            .run(listOf(ChatMessage("1", "hello", true, MessageOrigin.AI)))
    }

    @Test
    fun policy() {
        fun decide(
            autoMode: Boolean,
            actions: Int,
        ) = decideAction(autoMode, actionsSoFar = actions, maxActions = 5)

        assertEquals(ActionDecision.PROPOSE, decide(autoMode = false, actions = 0))
        assertEquals(ActionDecision.APPLY, decide(autoMode = true, actions = 4))
        assertEquals(ActionDecision.REJECT, decide(autoMode = true, actions = 5))
        assertEquals(ActionDecision.REJECT, decide(autoMode = false, actions = 5))
    }

    @Test
    fun theLimitsComeFromTheSettings() =
        runTest {
            val provider = ScriptedProvider(calls("add", "add"), calls("read"))
            val settings =
                Settings().apply {
                    maxActions = 1
                    maxToolRounds = 2
                }

            val turn = run(provider, settings)

            assertEquals(1, turn.cards.size)
            assertEquals(4, provider.requests.size)
        }

    @Test
    fun theChatAsksForMediumEffort() =
        runTest {
            val provider = ScriptedProvider(answer)

            run(provider)

            assertEquals(LlmEffort.MEDIUM, provider.requests.single().effort)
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
    fun autoModeAppliesChangesAndDeletes() =
        runTest {
            val turn = run(ScriptedProvider(calls("add", "delete"), answer), Settings(autoMode = true))

            assertEquals(listOf(ActionStatus.DONE, ActionStatus.DONE), turn.cards.map { it.status })
            assertEquals(2, handler.applied)
        }

    @Test
    fun tooManyChangesAreRejected() =
        runTest {
            val names = Array(DEFAULT_MAX_ACTIONS + 1) { "add" }
            val provider = ScriptedProvider(calls(*names), answer)

            val turn = run(provider)

            assertEquals(DEFAULT_MAX_ACTIONS, turn.cards.size)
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

            assertEquals(Settings().maxToolRounds + 2, provider.requests.size)
            assertEquals(LlmFailure.TOO_MANY_STEPS, turn.failure?.kind)
        }

    @Test
    fun outOfRoundsTheModelGetsOneRequestToReport() =
        runTest {
            val provider = ScriptedProvider(calls("read"), calls("add"), answer)

            val turn = run(provider, Settings(autoMode = true).apply { maxToolRounds = 1 })

            assertEquals("answer", turn.text)
            assertEquals(0, handler.applied)
            assertTrue(provider.lastToolResults().single().isError)
        }

    @Test
    fun withoutAccessNoToolsAreOffered() =
        runTest {
            val provider = ScriptedProvider(answer)

            run(provider, Settings(dataAccess = false))

            assertEquals(emptyList(), provider.requests.single().tools)
        }

    private fun opening(vararg modules: String) =
        LlmResult.Success(
            text = "",
            toolCalls =
                listOf(
                    ToolCall(
                        "open",
                        "open_modules",
                        JsonObject(mapOf("modules" to JsonArray(modules.map { JsonPrimitive(it) }))),
                    ),
                ),
            turn = LlmMessage.ModelTurn(JsonArray(emptyList())),
        )

    @Test
    fun moduleToolsAreSentDeferredAndLoadedOnRequest() =
        runTest {
            val provider = ScriptedProvider(opening("things"), answer)

            run(provider)

            val sent = provider.requests.first().tools
            assertEquals(listOf("open_modules", "read", "add", "delete"), sent.map { it.name })
            assertEquals(listOf(false, true, true, true), sent.map { it.deferred })
            // The same list every time, so earlier thinking stays valid.
            assertEquals(sent, provider.requests.last().tools)
            assertEquals(listOf("read", "add", "delete"), provider.lastToolResults().single().loadedTools)
        }

    @Test
    fun openingAModuleIsNotAToolRoundButRepeatingItIs() =
        runTest {
            val provider = ScriptedProvider(opening("things"))

            run(provider, Settings().apply { maxToolRounds = 2 })

            assertEquals(5, provider.requests.size)
        }

    @Test
    fun anUnknownModuleIsAnError() =
        runTest {
            val provider = ScriptedProvider(opening("nope"), answer)

            run(provider)

            assertTrue(provider.lastToolResults().single().isError)
        }

    /** One request with three changes in it, followed by a new message. */
    private suspend fun sentHistory(dataAccess: Boolean): List<String> {
        val card = ActionCard("change", JsonObject(emptyMap()), ActionStatus.DONE)

        fun typed(
            text: String,
            fromUser: Boolean,
        ) = ChatMessage(text, text, fromUser, MessageOrigin.AI)

        fun change(name: String) = ChatMessage(name, name, false, MessageOrigin.ACTION, card)

        val provider = ScriptedProvider(answer)
        val chat =
            listOf(
                typed("add three", true),
                change("Add a"),
                change("Add b"),
                change("Add c"),
                typed("done", false),
                typed("thanks", true),
            )
        AgentRunner(provider, toolbox, Settings(dataAccess = dataAccess)) { LocalDateTime(2026, 12, 13, 9, 0) }
            .run(chat)

        return provider.requests
            .single()
            .messages
            .filterIsInstance<LlmMessage.Chat>()
            .map { it.text }
    }

    @Test
    fun theChangesOfOneAnswerAreSentAsOneRecord() =
        runTest {
            val record = "[Add a: done; Add b: done; Add c: done]"

            assertEquals(listOf("add three", record, "done", "thanks"), sentHistory(dataAccess = true))
        }

    @Test
    fun withoutAccessNoRecordIsSent() =
        runTest {
            assertEquals(listOf("add three", "done", "thanks"), sentHistory(dataAccess = false))
        }

    @Test
    fun recordsOfAModuleThatIsSwitchedOffAreNotSent() =
        runTest {
            fun module(
                name: String,
                type: String,
                allowed: Boolean,
            ) = AgentModule(
                name = name,
                summary = name,
                tools = emptyList(),
                handlers =
                    listOf(
                        object : ActionHandler by CountingHandler() {
                            override val type = type
                        },
                    ),
                allowed = { allowed },
            )

            fun change(
                text: String,
                type: String,
            ) = ChatMessage(
                text,
                text,
                false,
                MessageOrigin.ACTION,
                ActionCard(type, JsonObject(emptyMap()), ActionStatus.DONE),
            )

            val modules = listOf(module("on", "todo", allowed = true), module("off", "recipe", allowed = false))
            val provider = ScriptedProvider(answer)
            val chat =
                listOf(
                    ChatMessage("0", "add both", true, MessageOrigin.AI),
                    change("Add todo", "todo"),
                    change("Save recipe", "recipe"),
                    ChatMessage("1", "hello", true, MessageOrigin.AI),
                )

            AgentRunner(provider, AgentToolbox(modules), Settings()) { LocalDateTime(2026, 12, 13, 9, 0) }.run(chat)

            val sent =
                provider.requests
                    .single()
                    .messages
                    .filterIsInstance<LlmMessage.Chat>()
                    .joinToString { it.text }
            assertTrue("Add todo" in sent)
            assertTrue("Save recipe" !in sent)
        }

    @Test
    fun confirmAllOnlyCoversTheLatestAnswer() {
        val open = ActionCard("change", JsonObject(emptyMap()), ActionStatus.OPEN)

        fun card(id: String) = ChatMessage(id, "Change", false, MessageOrigin.ACTION, open)

        fun typed(id: String) = ChatMessage(id, "hi", true, MessageOrigin.AI)

        val chat = listOf(typed("1"), card("old"), typed("2"), card("a"), card("b"))

        assertEquals(listOf("a", "b"), openCardsOfLastAnswer(chat).map { it.id })
    }
}
