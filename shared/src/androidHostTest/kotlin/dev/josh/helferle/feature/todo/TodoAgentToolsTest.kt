package dev.josh.helferle.feature.todo

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.ai.AgentModule
import dev.josh.helferle.core.ai.AgentToolbox
import dev.josh.helferle.core.ai.ToolOutcome
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.todo.ai.TodoAgentTools
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class TodoAgentToolsTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also { HelferleDatabase.Schema.create(it) }
    private val todos =
        TodoUseCases(
            SqlDelightTodoRepository(HelferleDatabase(driver)),
            RandomIdGenerator,
            TimeProvider { 1 },
        )
    private val module = TodoAgentTools(todos)
    private val toolbox =
        module.let {
            AgentToolbox(listOf(AgentModule("todo", "todos", it.tools, it.handlers)))
        }

    private fun input(vararg fields: Pair<String, String>) =
        JsonObject(fields.associate { it.first to JsonPrimitive(it.second) })

    private suspend fun call(
        name: String,
        input: JsonObject,
    ) = module.tools.first { it.spec.name == name }.run(input)

    private suspend fun titles() = todos.observeTodos().first().map { it.title }

    @Test
    fun addProposesFirstAndCanBeAppliedAndUndone() =
        runTest {
            val outcome = call("todo_add", input("title" to "Dentist", "due_date" to "2026-12-18"))

            val action = assertIs<ToolOutcome.Action>(outcome).action
            assertEquals("Add todo \"Dentist\" (due 2026-12-18)", action.summary)
            assertEquals(emptyList(), titles())

            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(listOf("Dentist"), titles())

            handler.undo(action.payload, undoData)
            assertEquals(emptyList(), titles())
        }

    private fun many(vararg titles: String) =
        JsonObject(mapOf("todos" to JsonArray(titles.map { input("title" to it, "notes" to "Cook it") })))

    @Test
    fun severalTodosAreOneChangeWithOneUndo() =
        runTest {
            val action = assertIs<ToolOutcome.Action>(call("todo_add_many", many("Porridge", "Bolognese"))).action
            assertEquals("Add 2 todos: Porridge, Bolognese", action.summary)

            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(setOf("Porridge", "Bolognese"), titles().toSet())

            todos.delete(
                todos
                    .observeTodos()
                    .first()
                    .first()
                    .id,
            )
            handler.undo(action.payload, undoData)
            assertEquals(emptyList(), titles())
        }

    @Test
    fun severalTodosWithATakenOrRepeatedTitleAreRejected() =
        runTest {
            todos.add(TodoDraft("Porridge"))

            assertIs<ToolOutcome.Error>(call("todo_add_many", many("porridge", "Bolognese")))
            assertIs<ToolOutcome.Error>(call("todo_add_many", many("Soup", "soup")))
            assertIs<ToolOutcome.Error>(call("todo_add_many", many()))
        }

    @Test
    fun updateKeepsUntouchedFieldsAndUndoRestores() =
        runTest {
            val id = todos.add(TodoDraft("Dentist", notes = "Bring card"))
            val action =
                assertIs<ToolOutcome.Action>(call("todo_update", input("id" to id, "title" to "Doctor"))).action
            val handler = toolbox.handler(action.type)

            val undoData = handler.apply(action.payload)
            val changed = todos.observeTodos().first().single()
            assertEquals("Doctor", changed.title)
            assertEquals("Bring card", changed.notes)

            handler.undo(action.payload, undoData)
            assertEquals(listOf("Dentist"), titles())
        }

    @Test
    fun completeAndDeleteCanBeUndone() =
        runTest {
            val id = todos.add(TodoDraft("Dentist"))
            val completeInput =
                buildJsonObject {
                    put("id", id)
                    put("completed", true)
                }
            val complete = assertIs<ToolOutcome.Action>(call("todo_complete", completeInput)).action
            val delete = assertIs<ToolOutcome.Action>(call("todo_delete", input("id" to id))).action

            val beforeComplete = toolbox.handler(complete.type).apply(complete.payload)
            assertTrue(
                todos
                    .observeTodos()
                    .first()
                    .single()
                    .completed,
            )
            toolbox.handler(complete.type).undo(complete.payload, beforeComplete)
            assertTrue(
                !todos
                    .observeTodos()
                    .first()
                    .single()
                    .completed,
            )

            val beforeDelete = toolbox.handler(delete.type).apply(delete.payload)
            assertEquals(emptyList(), titles())
            toolbox.handler(delete.type).undo(delete.payload, beforeDelete)
            assertEquals(listOf("Dentist"), titles())
        }

    @Test
    fun anOpenTitleIsNotAddedTwice() =
        runTest {
            todos.add(TodoDraft("Dentist"))

            assertIs<ToolOutcome.Error>(call("todo_add", input("title" to "dentist", "due_date" to "2026-12-18")))
        }

    @Test
    fun aDeletedTodoIsFoundInTheTrashAndRestored() =
        runTest {
            val id = todos.add(TodoDraft("Dentist"))
            todos.delete(id)

            val found = assertIs<ToolOutcome.Data>(call("todo_trash", input()))
            assertTrue(id in found.json.toString())

            val action = assertIs<ToolOutcome.Action>(call("todo_restore", input("id" to id))).action
            val handler = toolbox.handler(action.type)
            val undoData = handler.apply(action.payload)
            assertEquals(listOf("Dentist"), titles())

            handler.undo(action.payload, undoData)
            assertEquals(emptyList(), titles())
        }

    @Test
    fun unknownIdIsAnError() =
        runTest {
            assertIs<ToolOutcome.Error>(call("todo_delete", input("id" to "made-up")))
        }
}
