package dev.josh.helferle.feature.assistant.domain

import dev.josh.helferle.core.ai.AgentModule
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.core.ai.objectSchema
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val OPEN_MODULES = "open_modules"
private const val OUT_OF_ROUNDS =
    "Not run: no tool rounds are left for this message. Do not call tools. Tell the user briefly what is done " +
        "and what is still missing."

/** What one user message led to. Cards stay even when a later model call fails. */
data class AgentTurn(
    val cards: List<ActionCard> = emptyList(),
    val text: String? = null,
    val failure: LlmResult.Failure? = null,
)

/**
 * Runs one bounded turn: calls the model, runs the tools it asks for, and repeats until it answers.
 * It knows neither the provider's JSON nor the modules' use cases.
 */
class AgentRunner(
    private val llm: LlmProvider,
    private val toolbox: AgentToolbox,
    private val settings: AiSettings,
    private val now: () -> LocalDateTime,
) {
    /** [chat] is the conversation so far and ends with the user's new message. */
    suspend fun run(chat: List<ChatMessage>): AgentTurn {
        val modules = toolbox.modules.filter { it.allowed() }
        val system = systemPrompt(modules)
        val tools = toolSpecs(modules)
        val opened = mutableSetOf<String>()
        val messages = mutableListOf<LlmMessage>()
        // Cards are records of changes to todos and lists, so they follow that access.
        messages += history(chat, settings.dataAccess)
        val cards = mutableListOf<ActionCard>()

        val maxRounds = settings.maxToolRounds.coerceIn(TOOL_ROUNDS_RANGE)
        var round = 0
        var closing = false
        while (true) {
            val reply =
                when (val result = llm.reply(LlmRequest(system, messages.toList(), tools, effort = LlmEffort.MEDIUM))) {
                    is LlmResult.Failure -> return AgentTurn(cards, failure = result)
                    is LlmResult.Success -> result
                }
            val turn = reply.turn
            if (reply.toolCalls.isEmpty() || turn == null || modules.isEmpty()) return finish(cards, reply.text)
            if (closing) {
                return AgentTurn(cards, failure = LlmResult.Failure(LlmFailure.TOO_MANY_STEPS))
            }
            messages += turn
            if (round == maxRounds) {
                // Without this request the user would get no words at all about a half finished job.
                closing = true
                messages +=
                    LlmMessage.ToolResults(reply.toolCalls.map { ToolResult(it.id, OUT_OF_ROUNDS, isError = true) })
                continue
            }
            val openedBefore = opened.size
            // One result per call, all in one message.
            val results =
                reply.toolCalls.map {
                    if (it.name == OPEN_MODULES) openModules(it, modules, opened) else runTool(it, modules, cards)
                }
            messages += LlmMessage.ToolResults(results)
            // Opening something new is free; everything else counts, so the loop stays bounded.
            val onlyOpened = reply.toolCalls.all { it.name == OPEN_MODULES } && opened.size > openedBefore
            if (!onlyOpened) round++
        }
    }

    private fun finish(
        cards: List<ActionCard>,
        text: String,
    ): AgentTurn =
        when {
            text.isNotBlank() -> AgentTurn(cards, text)
            cards.isNotEmpty() -> AgentTurn(cards)
            else -> AgentTurn(failure = LlmResult.Failure(LlmFailure.OTHER, "Empty answer"))
        }

    /**
     * All tools go along with every request, but deferred: the model only gets to see those of the
     * modules it opens. So a message costs no more than what it needs (ADR 0022).
     */
    private fun toolSpecs(modules: List<AgentModule>): List<ToolSpec> {
        if (modules.isEmpty()) return emptyList()
        val schema =
            objectSchema(required = listOf("modules")) {
                putJsonObject("modules") {
                    put("type", "array")
                    putJsonObject("items") {
                        put("type", "string")
                        putJsonArray("enum") { modules.forEach { add(JsonPrimitive(it.name)) } }
                    }
                }
            }
        val opener = ToolSpec(OPEN_MODULES, "Makes the tools of these modules usable.", schema, strict = false)
        return listOf(opener) + modules.flatMap { module -> module.tools.map { it.spec.copy(deferred = true) } }
    }

    private fun openModules(
        call: ToolCall,
        modules: List<AgentModule>,
        opened: MutableSet<String>,
    ): ToolResult {
        val asked = (call.input["modules"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        val found = modules.filter { it.name in asked }
        if (found.isEmpty()) return ToolResult(call.id, "No such module.", isError = true)
        opened += found.map { it.name }
        val names = found.flatMap { module -> module.tools.map { it.spec.name } }
        return ToolResult(call.id, "", loadedTools = names)
    }

    private suspend fun runTool(
        call: ToolCall,
        modules: List<AgentModule>,
        cards: MutableList<ActionCard>,
    ): ToolResult {
        fun error(message: String) = ToolResult(call.id, message, isError = true)

        val tool =
            modules.firstNotNullOfOrNull { module -> module.tools.firstOrNull { it.spec.name == call.name } }
                ?: return error("Unknown tool ${call.name}")
        return try {
            when (val outcome = tool.run(call.input)) {
                is ToolOutcome.Data -> {
                    ToolResult(call.id, outcome.json.toString())
                }

                is ToolOutcome.Error -> {
                    error(outcome.message)
                }

                is ToolOutcome.Action -> {
                    val action = outcome.action
                    val decision =
                        decideAction(
                            autoMode = settings.autoMode,
                            actionsSoFar = cards.size,
                            maxActions = settings.maxActions.coerceIn(MAX_ACTIONS_RANGE),
                        )
                    when (decision) {
                        ActionDecision.APPLY -> {
                            val undoData = toolbox.handler(action.type).apply(action.payload)
                            cards += ActionCard(action, ActionStatus.DONE, undoData)
                            ToolResult(call.id, "Done.")
                        }

                        ActionDecision.PROPOSE -> {
                            cards += ActionCard(action, ActionStatus.OPEN)
                            ToolResult(call.id, "Proposed, not saved yet. The user has to confirm the card.")
                        }

                        ActionDecision.REJECT -> {
                            error("Too many changes in one message. Stop and tell the user.")
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error(e.message ?: "The tool failed")
        }
    }

    /**
     * The stored chat as the model gets it: typed texts, and one record line for the changes of an answer.
     * Changes made by a module that is switched off now are left out.
     */
    private fun history(
        chat: List<ChatMessage>,
        access: Boolean,
    ): List<LlmMessage.Chat> {
        val sent = mutableListOf<LlmMessage.Chat>()
        val records = mutableListOf<String>()
        val hidden =
            toolbox.modules
                .filterNot { it.allowed() }
                .flatMap { module -> module.handlers.map { it.type } }
                .toSet()

        fun addRecords() {
            if (records.isEmpty()) return
            sent += LlmMessage.Chat(LlmRole.ASSISTANT, records.joinToString("; ", prefix = "[", postfix = "]"))
            records.clear()
        }

        chat.forEach { message ->
            val card = message.card
            when {
                message.origin == MessageOrigin.AI -> {
                    addRecords()
                    val role = if (message.fromUser) LlmRole.USER else LlmRole.ASSISTANT
                    sent += LlmMessage.Chat(role, message.text)
                }

                // A card names the user's data, so it is only sent while access is on.
                message.origin == MessageOrigin.ACTION && card != null && access && card.type !in hidden -> {
                    // With the id, a follow-up like "add a date to it" updates instead of adding.
                    val id = (card.payload["id"] ?: card.undoData?.get("id"))?.jsonPrimitive?.contentOrNull
                    val idText = id?.let { ", id $it" }.orEmpty()
                    records += "${message.text}: ${card.status.code}$idText"
                }
            }
        }
        addRecords()
        return trimHistory(sent)
    }

    private fun systemPrompt(modules: List<AgentModule>): String {
        val time = now()
        val base =
            "You are Helferle, a private personal assistant inside a phone app. Answer briefly, in the " +
                "user's language. Now it is ${time.dayOfWeek.name.lowercase()}, ${time.date}, " +
                "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}."
        val data =
            if (modules.isEmpty()) {
                "You cannot read or change the user's todos, shopping lists, workouts or other data. The " +
                    "user can allow access in the settings."
            } else {
                "The user's data is in modules: " +
                    modules.joinToString("; ") { "${it.name} (${it.summary})" } +
                    ". Before using a module's tools, open it with $OPEN_MODULES, all the ones the " +
                    "message needs at once. Data outside these modules cannot be reached; the user can " +
                    "allow access in the settings. Use ids only from tool results or records. Never say a " +
                    "change is saved unless the tool result says Done. If it says Proposed, ask the user " +
                    "to confirm the card. Lines in [brackets] are records written by the app; never write " +
                    "them yourself. " + modules.joinToString(" ") { it.instructions() }
            }
        return "$base $data"
    }
}
