package dev.josh.helferle.core.ai

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

// The contract between the AI chat and the modules (ADR 0016). Modules depend on this file,
// never on the assistant feature.

/** How a tool is described to the model. */
data class ToolSpec(
    val name: String,
    val description: String,
    /** JSON Schema of the input. */
    val inputSchema: JsonObject,
)

/** Something the model may call. It reads data or describes a change; it never writes. */
interface AgentTool {
    val spec: ToolSpec

    suspend fun run(input: JsonObject): ToolOutcome
}

sealed interface ToolOutcome {
    /** The result of a read. Keep it compact: it is sent to the model. */
    data class Data(
        val json: JsonElement,
    ) : ToolOutcome

    /** A change the model asks for. The app decides whether to apply it or ask the user first. */
    data class Action(
        val action: AgentAction,
    ) : ToolOutcome

    /** Bad input or an unknown id. The model sees the message and can correct itself. */
    data class Error(
        val message: String,
    ) : ToolOutcome
}

/** A change as plain data, so it can be stored in the chat and applied later. */
data class AgentAction(
    val type: String,
    val payload: JsonObject,
    /** Shown to the user, for example `Add todo "Dentist"`. */
    val summary: String,
)

/** Applies one type of [AgentAction] through the module's use cases, and takes it back. */
interface ActionHandler {
    val type: String

    /** Returns what [undo] needs to restore the old state. */
    suspend fun apply(payload: JsonObject): JsonObject

    suspend fun undo(
        payload: JsonObject,
        undoData: JsonObject,
    )
}

/** Everything the modules offer to the AI. */
class AgentToolbox(
    tools: List<AgentTool> = emptyList(),
    handlers: List<ActionHandler> = emptyList(),
    /** One hint per module for the system prompt. */
    instructions: List<String> = emptyList(),
) {
    private val toolsByName = tools.associateBy { it.spec.name }
    private val handlersByType = handlers.associateBy { it.type }

    val specs: List<ToolSpec> = tools.map { it.spec }

    val instructions: String = instructions.joinToString(" ")

    fun tool(name: String): AgentTool? = toolsByName[name]

    fun handler(type: String): ActionHandler = requireNotNull(handlersByType[type]) { "Unknown action $type" }
}
