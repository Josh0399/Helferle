package dev.josh.helferle.core.ai

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// Helpers for the modules' AI tools.

/** A tool with a strict object schema: no other fields than [properties]. */
fun agentTool(
    name: String,
    description: String,
    required: List<String> = emptyList(),
    strict: Boolean = true,
    properties: JsonObjectBuilder.() -> Unit,
    run: suspend (JsonObject) -> ToolOutcome,
): AgentTool =
    object : AgentTool {
        override val spec = ToolSpec(name, description, objectSchema(required, properties), strict)

        override suspend fun run(input: JsonObject) = run(input)
    }

/** An object schema as strict tools need it, also for objects inside arrays. */
fun objectSchema(
    required: List<String> = emptyList(),
    properties: JsonObjectBuilder.() -> Unit,
): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties", properties)
        putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
        put("additionalProperties", false)
    }

fun JsonObjectBuilder.property(
    name: String,
    type: String,
    description: String,
    values: List<String>? = null,
) {
    putJsonObject(name) {
        put("type", type)
        put("description", description)
        if (values != null) putJsonArray("enum") { values.forEach { add(JsonPrimitive(it)) } }
    }
}

fun actionHandler(
    type: String,
    apply: suspend (JsonObject) -> JsonObject,
    undo: suspend (JsonObject, JsonObject) -> Unit,
): ActionHandler =
    object : ActionHandler {
        override val type = type

        override suspend fun apply(payload: JsonObject) = apply(payload)

        override suspend fun undo(
            payload: JsonObject,
            undoData: JsonObject,
        ) = undo(payload, undoData)
    }

fun proposedAction(
    type: String,
    payload: JsonObject,
    summary: String,
) = ToolOutcome.Action(AgentAction(type, payload, summary))

fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

fun JsonObject.flag(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull

fun JsonObject.number(name: String): Double? = (this[name] as? JsonPrimitive)?.doubleOrNull
