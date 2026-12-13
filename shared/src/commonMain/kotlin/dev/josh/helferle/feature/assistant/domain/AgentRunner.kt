package dev.josh.helferle.feature.assistant.domain

import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.LocalDateTime

/** After this many rounds of tool calls the model has to answer. */
const val MAX_TOOL_ROUNDS = 4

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

        var round = 0
        while (true) {
            val reply =
                when (val result = llm.reply(LlmRequest(system, messages.toList(), tools))) {
                    is LlmResult.Failure -> return AgentTurn(cards, failure = result)
                    is LlmResult.Success -> result
                }
            val turn = reply.turn
            if (reply.toolCalls.isEmpty() || turn == null || !access || round == MAX_TOOL_ROUNDS) {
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
                    when (decideAction(settings.autoMode, action.destructive, cards.size)) {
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

    private fun history(
        chat: List<ChatMessage>,
        access: Boolean,
    ): List<LlmMessage.Chat> =
        chat
            .mapNotNull { message ->
                val role = if (message.fromUser) LlmRole.USER else LlmRole.ASSISTANT
                val card = message.card
                when {
                    message.origin == MessageOrigin.AI -> {
                        LlmMessage.Chat(role, message.text)
                    }

                    // A card names the user's data, so it is only sent while access is on.
                    message.origin == MessageOrigin.ACTION && card != null && access -> {
                        LlmMessage.Chat(role, "[${message.text}: ${card.status.code}]")
                    }

                    else -> {
                        null
                    }
                }
            }.let { trimHistory(it) }

    private fun systemPrompt(access: Boolean): String {
        val time = now()
        val base =
            "You are Helferle, a private personal assistant inside a phone app. Answer briefly, in the " +
                "user's language. Now it is ${time.dayOfWeek.name.lowercase()}, ${time.date}, " +
                "${time.hour.toString().padStart(2, '0')}:${time.minute.toString().padStart(2, '0')}."
        val data =
            if (access) {
                "You can read and change the user's todos with the tools. Shopping lists are not available " +
                    "to you yet. Use ids only from tool results. Never say a change is saved unless the tool " +
                    "result says Done. If it says Proposed, ask the user to confirm the card. Lines in " +
                    "[brackets] are records written by the app; never write them yourself."
            } else {
                "You cannot read or change the user's todos, lists or other data. The user can allow " +
                    "access to todos in the settings."
            }
        return "$base $data"
    }
}
