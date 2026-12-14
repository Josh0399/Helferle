package dev.josh.helferle.feature.assistant.domain

import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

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
        val access = settings.dataAccess
        val system = systemPrompt(access)
        val tools = if (access) toolbox.specs else emptyList()
        val messages = mutableListOf<LlmMessage>()
        messages += history(chat, access)
        val cards = mutableListOf<ActionCard>()

        val maxRounds = settings.maxToolRounds.coerceIn(TOOL_ROUNDS_RANGE)
        var round = 0
        while (true) {
            val reply =
                when (val result = llm.reply(LlmRequest(system, messages.toList(), tools))) {
                    is LlmResult.Failure -> return AgentTurn(cards, failure = result)
                    is LlmResult.Success -> result
                }
            val turn = reply.turn
            if (reply.toolCalls.isEmpty() || turn == null || !access || round == maxRounds) {
                return finish(cards, reply.text)
            }
            round++
            messages += turn
            // One result per call, all in one message.
            messages += LlmMessage.ToolResults(reply.toolCalls.map { runTool(it, cards) })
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

    private suspend fun runTool(
        call: ToolCall,
        cards: MutableList<ActionCard>,
    ): ToolResult {
        fun error(message: String) = ToolResult(call.id, message, isError = true)

        val tool = toolbox.tool(call.name) ?: return error("Unknown tool ${call.name}")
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

    /** The stored chat as the model gets it: typed texts, and one record line for the changes of an answer. */
    private fun history(
        chat: List<ChatMessage>,
        access: Boolean,
    ): List<LlmMessage.Chat> {
        val sent = mutableListOf<LlmMessage.Chat>()
        val records = mutableListOf<String>()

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
                message.origin == MessageOrigin.ACTION && card != null && access -> {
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

    private fun systemPrompt(access: Boolean): String {
        val time = now()
        val base =
            "You are Helferle, a private personal assistant inside a phone app. Answer briefly, in the " +
                "user's language. Now it is ${time.dayOfWeek.name.lowercase()}, ${time.date}, " +
                "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}."
        val data =
            if (access) {
                "You can read and change the user's data with the tools. Use ids only from tool results " +
                    "or records. Never say a change is saved unless the tool result says Done. If it says " +
                    "Proposed, ask the user to confirm the card. Lines in [brackets] are records written by " +
                    "the app; never write them yourself. ${toolbox.instructions}"
            } else {
                "You cannot read or change the user's todos, shopping lists or other data. The user can " +
                    "allow access in the settings."
            }
        return "$base $data"
    }
}
