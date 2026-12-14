package dev.josh.helferle.feature.todo

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoPriority
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import dev.josh.helferle.feature.todo.domain.groupTodos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TodoUseCasesTest {
    private var counter = 0
    private var now = 1_000L
    private val ids = IdGenerator { "id-${counter++}" }
    private val time = TimeProvider { now++ }

    private val todos =
        run {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            HelferleDatabase.Schema.create(driver)
            TodoUseCases(SqlDelightTodoRepository(HelferleDatabase(driver)), ids, time)
        }

    private suspend fun add(title: String) = todos.add(TodoDraft(title))

    private suspend fun titles() = todos.observeTodos().first().map { it.title }

    @Test
    fun addedTodoIsTrimmedAndAppearsInList() =
        runTest {
            todos.add(TodoDraft(title = "  Buy milk  ", notes = "   "))
            val item = todos.observeTodos().first().single()
            assertEquals("Buy milk", item.title)
            assertNull(item.notes)
            assertEquals(item.createdAt, item.updatedAt)
        }

    private suspend fun manualOrder(priority: TodoPriority = TodoPriority.NONE) =
        groupTodos(todos.observeTodos().first(), byDate = false)
            .first { it.priority == priority }
            .todos
            .map { it.title }

    @Test
    fun movedTodosKeepTheirPlaceAndNewOnesGoToTheEnd() =
        runTest {
            val a = add("a")
            add("b")
            val c = add("c")

            todos.move(c, afterId = null)
            todos.move(a, afterId = c)
            add("d")

            assertEquals(listOf("c", "a", "b", "d"), manualOrder())
        }

    @Test
    fun aNewPriorityPutsTheTodoAtTheEndOfThatGroup() =
        runTest {
            val moved = add("first")
            todos.add(TodoDraft("urgent", priority = TodoPriority.HIGH))

            todos.update(moved, TodoDraft("first", priority = TodoPriority.HIGH))

            assertEquals(listOf("urgent", "first"), manualOrder(TodoPriority.HIGH))
        }

    @Test
    fun editingATodoKeepsItsPlace() =
        runTest {
            val a = add("a")
            add("b")

            todos.update(a, TodoDraft("a2"))

            assertEquals(listOf("a2", "b"), manualOrder())
        }

    @Test
    fun groupsGoFromHighToNoneAndSortByDate() =
        runTest {
            add("someday")
            todos.add(TodoDraft("later", dueDate = LocalDate(2026, 12, 31)))
            todos.add(TodoDraft("soon", dueDate = LocalDate(2026, 12, 20)))
            todos.add(TodoDraft("urgent", priority = TodoPriority.HIGH))

            val groups = groupTodos(todos.observeTodos().first(), byDate = true)

            assertEquals(listOf(TodoPriority.HIGH, TodoPriority.NONE), groups.map { it.priority })
            assertEquals(listOf("soon", "later", "someday"), groups.last().todos.map { it.title })
        }

    @Test
    fun blankTitleIsRejected() =
        runTest {
            assertFailsWith<IllegalArgumentException> { add("   ") }
        }

    @Test
    fun completedTodosSortLast() =
        runTest {
            val first = add("First")
            add("Second")
            todos.setCompleted(first, true)
            val items = todos.observeTodos().first()
            assertEquals(listOf("Second", "First"), items.map { it.title })
            assertNotNull(items.last().completedAt)
        }

    @Test
    fun uncompletingClearsCompletedAt() =
        runTest {
            val id = add("Toggle me")
            todos.setCompleted(id, true)
            todos.setCompleted(id, false)
            assertNull(
                todos
                    .observeTodos()
                    .first()
                    .single()
                    .completedAt,
            )
        }

    @Test
    fun deletedTodoMovesToTrashAndCanBeRestored() =
        runTest {
            val id = add("Temporary")
            todos.delete(id)
            assertTrue(todos.observeTodos().first().isEmpty())
            val trashed = todos.observeTrash().first().single()
            assertEquals(id, trashed.id)
            assertNotNull(trashed.deletedAt)
            todos.restore(id)
            assertEquals(listOf(id), todos.observeTodos().first().map { it.id })
            assertTrue(todos.observeTrash().first().isEmpty())
        }

    @Test
    fun deleteForeverRemovesTrashedTodo() =
        runTest {
            val id = add("Gone soon")
            todos.delete(id)
            todos.deleteForever(id)
            assertTrue(todos.observeTrash().first().isEmpty())
            assertTrue(todos.observeTodos().first().isEmpty())
        }

    @Test
    fun deleteForeverIgnoresActiveTodo() =
        runTest {
            val id = add("Still needed")
            todos.deleteForever(id)
            assertEquals(listOf("Still needed"), titles())
        }

    @Test
    fun emptyTrashOnlyRemovesTrashedTodos() =
        runTest {
            add("Keep")
            todos.delete(add("Trash 1"))
            todos.delete(add("Trash 2"))
            todos.emptyTrash()
            assertTrue(todos.observeTrash().first().isEmpty())
            assertEquals(listOf("Keep"), titles())
        }

    @Test
    fun updateChangesAllFieldsAndTouchesUpdatedAt() =
        runTest {
            val id = add("Draft")
            val draft =
                TodoDraft(
                    title = " Final ",
                    notes = "Some notes",
                    dueDate = LocalDate(2026, 12, 31),
                    dueTime = LocalTime(9, 30),
                    priority = TodoPriority.HIGH,
                )
            todos.update(id, draft)

            val item = todos.observeTodos().first().single()
            assertEquals(draft.copy(title = "Final"), item.toDraft())
            assertTrue(item.updatedAt > item.createdAt)
        }

    @Test
    fun updateWithBlankTitleIsRejected() =
        runTest {
            val id = add("Keep me")
            assertFailsWith<IllegalArgumentException> { todos.update(id, TodoDraft("  ")) }
            assertEquals(listOf("Keep me"), titles())
        }

    @Test
    fun dueDateCanBeSetAndCleared() =
        runTest {
            val id = add("Pay rent")
            todos.setDue(id, LocalDate(2026, 12, 31), LocalTime(9, 0))
            val item = todos.observeTodos().first().single()
            assertEquals(LocalDate(2026, 12, 31), item.dueDate)
            assertEquals(LocalTime(9, 0), item.dueTime)
            todos.setDue(id, null)
            assertNull(
                todos
                    .observeTodos()
                    .first()
                    .single()
                    .dueDate,
            )
        }

    @Test
    fun dueTimeWithoutDateIsRejected() =
        runTest {
            val id = add("Call back")
            assertFailsWith<IllegalArgumentException> { todos.setDue(id, null, LocalTime(9, 0)) }
            assertFailsWith<IllegalArgumentException> {
                todos.add(TodoDraft("No date", dueTime = LocalTime(9, 0)))
            }
        }

    @Test
    fun openTodosSortByDueDateThenPriority() =
        runTest {
            val noDue = add("No due date")
            todos.update(noDue, TodoDraft("No due date", priority = TodoPriority.HIGH))
            val later = add("Later")
            val sooner = add("Sooner")
            val soonerUrgent = add("Sooner, urgent")
            todos.setDue(later, LocalDate(2027, 1, 15))
            todos.setDue(sooner, LocalDate(2026, 12, 20))
            todos.update(
                soonerUrgent,
                TodoDraft("Sooner, urgent", dueDate = LocalDate(2026, 12, 20), priority = TodoPriority.HIGH),
            )

            assertEquals(listOf("Sooner, urgent", "Sooner", "Later", "No due date"), titles())
        }
}
