package dev.josh.helferle.feature.todo.ai

import dev.josh.helferle.core.ai.ActionHandler
import dev.josh.helferle.core.ai.AgentAction
import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.ToolSpec
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoItem
import dev.josh.helferle.feature.todo.domain.TodoPriority
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import dev.josh.helferle.feature.todo.domain.validated
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val MAX_LISTED = 50
private const val MAX_NOTES = 100

private const val ADD = "todo_add"
private const val UPDATE = "todo_update"
private const val COMPLETE = "todo_complete"
private const val DELETE = "todo_delete"
private const val RESTORE = "todo_restore"

/** What the AI can do with todos. Everything goes through [TodoUseCases] (ADR 0005). */
class TodoAgentTools(
    private val todos: TodoUseCases,
) {
    val tools: List<AgentTool> =
        listOf(listTool(), addTool(), updateTool(), completeTool(), deleteTool(), trashTool(), restoreTool())

    val handlers: List<ActionHandler> =
        listOf(addHandler(), updateHandler(), completeHandler(), deleteHandler(), restoreHandler())

    private suspend fun all(): List<TodoItem> = todos.observeTodos().first()

    private suspend fun find(id: String?): TodoItem? = all().firstOrNull { it.id == id }

    private suspend fun require(id: String?): TodoItem =
        requireNotNull(find(id)) { "This todo does not exist any more" }

    private suspend fun trash(): List<TodoItem> = todos.observeTrash().first()

    // Tools ------------------------------------------------------------------

    private fun listTool() =
        tool(
            name = "todo_list",
            description =
                "Lists the user's todos with their ids. Call it before changing or deleting a todo, " +
                    "and when the user asks about their todos.",
            properties = {
                property("status", "string", "Which todos. Default: open.", listOf("open", "done", "all"))
                property("query", "string", "Only todos whose title or notes contain this text.")
            },
        ) { input ->
            val status = input.text("status") ?: "open"
            val query = input.text("query")
            val matches =
                all().filter { todo ->
                    val statusFits =
                        when (status) {
                            "done" -> todo.completed
                            "all" -> true
                            else -> !todo.completed
                        }
                    val textFits =
                        query == null ||
                            todo.title.contains(query, ignoreCase = true) ||
                            todo.notes?.contains(query, ignoreCase = true) == true
                    statusFits && textFits
                }
            ToolOutcome.Data(listJson(matches))
        }

    private fun addTool() =
        tool(
            name = ADD,
            description =
                "Adds one new todo. For several todos, call it once each. Do not use it to change a todo " +
                    "that already exists; use todo_update for that.",
            required = listOf("title"),
            properties = {
                property("title", "string", "Short title.")
                draftProperties()
                property("allow_duplicate", "boolean", "True only if the user wants a second todo with the same title.")
            },
        ) { input ->
            val title = input.text("title").orEmpty().trim()
            val existing = all().firstOrNull { !it.completed && it.title.equals(title, ignoreCase = true) }
            if (existing != null && input.flag("allow_duplicate") != true) {
                return@tool ToolOutcome.Error(
                    "An open todo with this title already exists (id ${existing.id}). Use todo_update to change it.",
                )
            }
            val draft = draft(input, base = TodoDraft(title = ""))
            action(ADD, input, "Add todo \"${draft.title}\"${dueText(draft)}")
        }

    private fun updateTool() =
        tool(
            name = UPDATE,
            description = "Changes a todo. Send only the fields that change.",
            required = listOf("id"),
            properties = {
                property("id", "string", "Id from todo_list.")
                property("title", "string", "New title.")
                draftProperties()
                property("clear_due", "boolean", "True removes the due date and time.")
            },
        ) { input ->
            val todo = find(input.text("id")) ?: return@tool unknownId()
            val draft = draft(input, base = todo.toDraft())
            val newTitle = if (draft.title != todo.title) " → \"${draft.title}\"" else ""
            action(UPDATE, input, "Change todo \"${todo.title}\"$newTitle${dueText(draft)}")
        }

    private fun completeTool() =
        tool(
            name = COMPLETE,
            description = "Marks a todo as done, or as open again.",
            required = listOf("id", "completed"),
            properties = {
                property("id", "string", "Id from todo_list.")
                property("completed", "boolean", "True for done.")
            },
        ) { input ->
            val todo = find(input.text("id")) ?: return@tool unknownId()
            val completed = input.flag("completed") ?: return@tool ToolOutcome.Error("completed is missing")
            val verb = if (completed) "Complete" else "Reopen"
            action(COMPLETE, input, "$verb todo \"${todo.title}\"")
        }

    private fun deleteTool() =
        tool(
            name = DELETE,
            description = "Moves one todo to the trash, from where it can be restored.",
            required = listOf("id"),
            properties = { property("id", "string", "Id from todo_list.") },
        ) { input ->
            val todo = find(input.text("id")) ?: return@tool unknownId()
            action(DELETE, input, "Delete todo \"${todo.title}\"")
        }

    private fun trashTool() =
        tool(
            name = "todo_trash",
            description = "Lists the deleted todos in the trash with their ids. They can be restored.",
            properties = { property("query", "string", "Only todos whose title contains this text.") },
        ) { input ->
            val query = input.text("query")
            val matches = trash().filter { query == null || it.title.contains(query, ignoreCase = true) }
            ToolOutcome.Data(listJson(matches))
        }

    private fun restoreTool() =
        tool(
            name = RESTORE,
            description = "Takes one todo out of the trash.",
            required = listOf("id"),
            properties = { property("id", "string", "Id from todo_trash.") },
        ) { input ->
            val todo =
                trash().firstOrNull { it.id == input.text("id") }
                    ?: return@tool ToolOutcome.Error("No todo with this id in the trash. Call todo_trash.")
            action(RESTORE, input, "Restore todo \"${todo.title}\"")
        }

    // Handlers ---------------------------------------------------------------

    private fun addHandler() =
        handler(
            type = ADD,
            apply = { payload ->
                val id = todos.add(draft(payload, base = TodoDraft(title = "")))
                buildJsonObject { put("id", id) }
            },
            undo = { _, undoData -> todos.delete(undoData.text("id")!!) },
        )

    private fun updateHandler() =
        handler(
            type = UPDATE,
            apply = { payload ->
                // Merged now, so edits made between proposal and confirmation are kept.
                val todo = require(payload.text("id"))
                todos.update(todo.id, draft(payload, base = todo.toDraft()))
                draftJson(todo.toDraft())
            },
            undo = { payload, undoData ->
                val todo = require(payload.text("id"))
                todos.update(todo.id, draft(undoData, base = TodoDraft(title = "")))
            },
        )

    private fun completeHandler() =
        handler(
            type = COMPLETE,
            apply = { payload ->
                val todo = require(payload.text("id"))
                todos.setCompleted(todo.id, payload.flag("completed") == true)
                buildJsonObject { put("completed", todo.completed) }
            },
            undo = { payload, undoData ->
                todos.setCompleted(require(payload.text("id")).id, undoData.flag("completed") == true)
            },
        )

    private fun restoreHandler() =
        handler(
            type = RESTORE,
            apply = { payload ->
                val id = payload.text("id")
                require(trash().any { it.id == id }) { "This todo is not in the trash any more" }
                todos.restore(id!!)
                JsonObject(emptyMap())
            },
            undo = { payload, _ -> todos.delete(payload.text("id")!!) },
        )

    private fun deleteHandler() =
        handler(
            type = DELETE,
            apply = { payload ->
                todos.delete(require(payload.text("id")).id)
                JsonObject(emptyMap())
            },
            undo = { payload, _ -> todos.restore(payload.text("id")!!) },
        )
}

private fun listJson(todos: List<TodoItem>): JsonObject =
    buildJsonObject {
        put("total", todos.size)
        putJsonArray("todos") {
            todos.take(MAX_LISTED).forEach { todo ->
                addJsonObject {
                    put("id", todo.id)
                    put("title", todo.title)
                    todo.notes?.let { put("notes", it.take(MAX_NOTES)) }
                    todo.dueDate?.let { put("due_date", it.toString()) }
                    todo.dueTime?.let { put("due_time", it.toString()) }
                    if (todo.priority != TodoPriority.NONE) put("priority", todo.priority.name.lowercase())
                    if (todo.completed) put("done", true)
                }
            }
        }
    }

// Input --------------------------------------------------------------------

/** [base] with the fields of [input] applied, checked by the same rules as the UI. */
private fun draft(
    input: JsonObject,
    base: TodoDraft,
): TodoDraft {
    val clearDue = input.flag("clear_due") == true
    val priority = input.text("priority")
    return TodoDraft(
        title = input.text("title") ?: base.title,
        notes = input.text("notes") ?: base.notes,
        dueDate = if (clearDue) null else input.text("due_date")?.let { LocalDate.parse(it) } ?: base.dueDate,
        dueTime = if (clearDue) null else input.text("due_time")?.let { LocalTime.parse(it) } ?: base.dueTime,
        priority = TodoPriority.entries.firstOrNull { it.name.equals(priority, ignoreCase = true) } ?: base.priority,
    ).validated()
}

private fun draftJson(draft: TodoDraft): JsonObject =
    buildJsonObject {
        put("title", draft.title)
        draft.notes?.let { put("notes", it) }
        draft.dueDate?.let { put("due_date", it.toString()) }
        draft.dueTime?.let { put("due_time", it.toString()) }
        put("priority", draft.priority.name.lowercase())
    }

private fun dueText(draft: TodoDraft): String =
    draft.dueDate?.let { date -> " (due $date${draft.dueTime?.let { " $it" }.orEmpty()})" }.orEmpty()

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

private fun JsonObject.flag(name: String): Boolean? = (this[name] as? JsonPrimitive)?.booleanOrNull

// Building blocks ------------------------------------------------------------

private fun JsonObjectBuilder.property(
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

private fun JsonObjectBuilder.draftProperties() {
    property("notes", "string", "Extra details.")
    property("due_date", "string", "Due date as YYYY-MM-DD.")
    property("due_time", "string", "Due time as HH:MM, 24 hours. Needs a due date.")
    property("priority", "string", "Priority.", listOf("none", "low", "medium", "high"))
}

/** A tool with a strict object schema: no other fields than [properties]. */
private fun tool(
    name: String,
    description: String,
    required: List<String> = emptyList(),
    properties: JsonObjectBuilder.() -> Unit,
    run: suspend (JsonObject) -> ToolOutcome,
): AgentTool =
    object : AgentTool {
        override val spec =
            ToolSpec(
                name = name,
                description = description,
                inputSchema =
                    buildJsonObject {
                        put("type", "object")
                        putJsonObject("properties", properties)
                        putJsonArray("required") { required.forEach { add(JsonPrimitive(it)) } }
                        put("additionalProperties", false)
                    },
            )

        override suspend fun run(input: JsonObject) = run(input)
    }

private fun handler(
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

private fun action(
    type: String,
    payload: JsonObject,
    summary: String,
) = ToolOutcome.Action(AgentAction(type, payload, summary))

private fun unknownId() = ToolOutcome.Error("No todo with this id. Call todo_list to get the ids.")
