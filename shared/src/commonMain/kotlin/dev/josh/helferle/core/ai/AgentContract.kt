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
    /** Guarantees inputs that match the schema. The API allows 20 strict tools per request. */
    val strict: Boolean = true,
    /** Sent along, but only shown to the model once it is loaded (ADR 0022). */
    val deferred: Boolean = false,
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

/** What one module offers to the AI. */
class AgentModule(
    /** Short id the model uses to open the module. */
    val name: String,
    /** A few words on what is in it, so the model knows when to open it. */
    val summary: String,
    val tools: List<AgentTool>,
    val handlers: List<ActionHandler> = emptyList(),
    /** A hint for the system prompt. Read for every message, so it can depend on the settings. */
    val instructions: () -> String = { "" },
    /** Whether the user lets the AI into this module right now. */
    val allowed: () -> Boolean = { true },
)

/** Everything the modules offer to the AI. */
class AgentToolbox(
    val modules: List<AgentModule> = emptyList(),
) {
    // Also of modules that are not allowed: an old card can still be confirmed or undone.
    private val handlersByType = modules.flatMap { it.handlers }.associateBy { it.type }

    fun handler(type: String): ActionHandler = requireNotNull(handlersByType[type]) { "Unknown action $type" }
}
