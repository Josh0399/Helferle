package dev.josh.helferle.feature.todo.ai

import dev.josh.helferle.core.ai.ActionHandler
import dev.josh.helferle.core.ai.AgentTool
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.ai.actionHandler
import dev.josh.helferle.core.ai.agentTool
import dev.josh.helferle.core.ai.flag
import dev.josh.helferle.core.ai.objectSchema
import dev.josh.helferle.core.ai.property
import dev.josh.helferle.core.ai.proposedAction
import dev.josh.helferle.core.ai.text
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoItem
import dev.josh.helferle.feature.todo.domain.TodoPriority
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import dev.josh.helferle.feature.todo.domain.validated
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

private const val MAX_LISTED = 50
private const val MAX_NOTES = 100

private const val ADD = "todo_add"
private const val ADD_MANY = "todo_add_many"
private const val MAX_ADDED = 30
private const val UPDATE = "todo_update"
private const val COMPLETE = "todo_complete"
private const val DELETE = "todo_delete"
private const val RESTORE = "todo_restore"

/** What the AI can do with todos. Everything goes through [TodoUseCases] (ADR 0005). */
class TodoAgentTools(
    private val todos: TodoUseCases,
) {
    val tools: List<AgentTool> =
        listOf(
            listTool(),
            addTool(),
            addManyTool(),
            updateTool(),
            completeTool(),
            deleteTool(),
            trashTool(),
            restoreTool(),
        )

    val handlers: List<ActionHandler> =
        listOf(addHandler(), addManyHandler(), updateHandler(), completeHandler(), deleteHandler(), restoreHandler())

    /** [recipesAsTodos]: whether todos are the place for recipes, which they are as long as there is no cookbook. */
    fun instructions(recipesAsTodos: Boolean): String {
        val base =
            "Todos: to change an existing todo, for example to give it a date, use todo_update and never " +
                "add it again. Deleted todos are in the trash and can be restored. Several new todos go into a " +
                "single todo_add_many call."
        if (!recipesAsTodos) return base
        return "$base A recipe todo has the dish as its title and in the notes the ingredients with amounts " +
            "and a few short numbered steps."
    }

    private suspend fun all(): List<TodoItem> = todos.observeTodos().first()

    private suspend fun find(id: String?): TodoItem? = all().firstOrNull { it.id == id }

    private suspend fun require(id: String?): TodoItem =
        requireNotNull(find(id)) { "This todo does not exist any more" }

    private suspend fun trash(): List<TodoItem> = todos.observeTrash().first()

    // Tools ------------------------------------------------------------------

    private fun listTool() =
        agentTool(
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
        agentTool(
            name = ADD,
            description =
                "Adds one new todo. For several todos, use todo_add_many. Do not use it to change a todo " +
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
                return@agentTool ToolOutcome.Error(
                    "An open todo with this title already exists (id ${existing.id}). Use todo_update to change it.",
                )
            }
            val draft = draft(input, base = TodoDraft(title = ""))
            proposedAction(ADD, input, "Add todo \"${draft.title}\"${dueText(draft)}")
        }

    // One change for all of them, so a week of recipes is one card with one Undo and fits the limit of changes.
    private fun addManyTool() =
        agentTool(
            name = ADD_MANY,
            description = "Adds several new todos at once, at most $MAX_ADDED. Use it whenever there is more than one.",
            required = listOf("todos"),
            strict = false,
            properties = {
                putJsonObject("todos") {
                    put("type", "array")
                    put(
                        "items",
                        objectSchema(required = listOf("title")) {
                            property("title", "string", "Short title.")
                            draftProperties()
                        },
                    )
                }
            },
        ) { input ->
            val drafts = drafts(input)
            if (drafts.isEmpty() || drafts.size > MAX_ADDED) {
                return@agentTool ToolOutcome.Error("Give between 1 and $MAX_ADDED todos")
            }
            val open = all().filterNot { it.completed }.map { it.title.lowercase() }
            val titles = drafts.map { it.title.lowercase() }
            val taken = drafts.filter { it.title.lowercase() in open }.map { it.title }
            if (taken.isNotEmpty()) {
                return@agentTool ToolOutcome.Error(
                    "Nothing added. Open todos with these titles already exist: ${taken.joinToString(", ")}. " +
                        "Leave them out or use other titles.",
                )
            }
            if (titles.distinct().size != titles.size) {
                return@agentTool ToolOutcome.Error("Nothing added. A title is in the call twice.")
            }
            val names = drafts.joinToString(", ") { it.title }
            proposedAction(
                ADD_MANY,
                input,
                if (drafts.size ==
                    1
                ) {
                    "Add todo \"$names\""
                } else {
                    "Add ${drafts.size} todos: $names"
                },
            )
        }

    private fun updateTool() =
        agentTool(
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
            val todo = find(input.text("id")) ?: return@agentTool unknownId()
            val draft = draft(input, base = todo.toDraft())
            val newTitle = if (draft.title != todo.title) " → \"${draft.title}\"" else ""
            proposedAction(UPDATE, input, "Change todo \"${todo.title}\"$newTitle${dueText(draft)}")
        }

    private fun completeTool() =
        agentTool(
            name = COMPLETE,
            description = "Marks a todo as done, or as open again.",
            required = listOf("id", "completed"),
            properties = {
                property("id", "string", "Id from todo_list.")
                property("completed", "boolean", "True for done.")
            },
        ) { input ->
            val todo = find(input.text("id")) ?: return@agentTool unknownId()
            val completed = input.flag("completed") ?: return@agentTool ToolOutcome.Error("completed is missing")
            val verb = if (completed) "Complete" else "Reopen"
            proposedAction(COMPLETE, input, "$verb todo \"${todo.title}\"")
        }

    private fun deleteTool() =
        agentTool(
            name = DELETE,
            description = "Moves one todo to the trash, from where it can be restored.",
            required = listOf("id"),
            properties = { property("id", "string", "Id from todo_list.") },
        ) { input ->
            val todo = find(input.text("id")) ?: return@agentTool unknownId()
            proposedAction(DELETE, input, "Delete todo \"${todo.title}\"")
        }

    private fun trashTool() =
        agentTool(
            name = "todo_trash",
            description = "Lists the deleted todos in the trash with their ids. They can be restored.",
            properties = { property("query", "string", "Only todos whose title contains this text.") },
        ) { input ->
            val query = input.text("query")
            val matches = trash().filter { query == null || it.title.contains(query, ignoreCase = true) }
            ToolOutcome.Data(listJson(matches))
        }

    private fun restoreTool() =
        agentTool(
            name = RESTORE,
            description = "Takes one todo out of the trash.",
            required = listOf("id"),
            properties = { property("id", "string", "Id from todo_trash.") },
        ) { input ->
            val todo =
                trash().firstOrNull { it.id == input.text("id") }
                    ?: return@agentTool ToolOutcome.Error("No todo with this id in the trash. Call todo_trash.")
            proposedAction(RESTORE, input, "Restore todo \"${todo.title}\"")
        }

    // Handlers ---------------------------------------------------------------

    private fun addHandler() =
        actionHandler(
            type = ADD,
            apply = { payload ->
                val id = todos.add(draft(payload, base = TodoDraft(title = "")))
                buildJsonObject { put("id", id) }
            },
            undo = { _, undoData -> todos.delete(undoData.text("id")!!) },
        )

    private fun addManyHandler() =
        actionHandler(
            type = ADD_MANY,
            apply = { payload ->
                val ids = drafts(payload).map { todos.add(it) }
                buildJsonObject { putJsonArray("ids") { ids.forEach { add(JsonPrimitive(it)) } } }
            },
            undo = { _, undoData ->
                val ids = (undoData["ids"] as JsonArray).map { (it as JsonPrimitive).content }
                // Only those that are still there: the user may have deleted some of them already.
                val present = all().map { it.id }.toSet()
                ids.filter { it in present }.forEach { todos.delete(it) }
            },
        )

    private fun updateHandler() =
        actionHandler(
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
        actionHandler(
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
        actionHandler(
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
        actionHandler(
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

private fun drafts(input: JsonObject): List<TodoDraft> =
    (input["todos"] as? JsonArray).orEmpty().map { draft(it as JsonObject, base = TodoDraft(title = "")) }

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

private fun JsonObjectBuilder.draftProperties() {
    property("notes", "string", "Extra details.")
    property("due_date", "string", "Due date as YYYY-MM-DD.")
    property("due_time", "string", "Due time as HH:MM, 24 hours. Needs a due date.")
    property("priority", "string", "Priority.", listOf("none", "low", "medium", "high"))
}

private fun unknownId() = ToolOutcome.Error("No todo with this id. Call todo_list to get the ids.")
