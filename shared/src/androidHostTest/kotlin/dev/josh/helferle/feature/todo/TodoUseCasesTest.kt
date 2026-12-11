package dev.josh.helferle.feature.todo

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.todo.domain.AddTodo
import dev.josh.helferle.feature.todo.domain.DeleteTodo
import dev.josh.helferle.feature.todo.domain.ObserveTodos
import dev.josh.helferle.feature.todo.domain.RestoreTodo
import dev.josh.helferle.feature.todo.domain.SetTodoCompleted
import dev.josh.helferle.feature.todo.domain.SetTodoDue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class TodoUseCasesTest {
    private var counter = 0
    private var now = 1_000L
    private val ids = IdGenerator { "id-${counter++}" }
    private val time = TimeProvider { now++ }

    private val repository =
        run {
            val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
            HelferleDatabase.Schema.create(driver)
            SqlDelightTodoRepository(HelferleDatabase(driver))
        }

    private val add = AddTodo(repository, ids, time)
    private val complete = SetTodoCompleted(repository, time)
    private val delete = DeleteTodo(repository, time)
    private val restore = RestoreTodo(repository, time)
    private val observe = ObserveTodos(repository)

    private val setDue = SetTodoDue(repository, time)

    @Test
    fun addedTodoAppearsInList() =
        runTest {
            add("  Buy milk  ")
            assertEquals(listOf("Buy milk"), observe().first().map { it.title })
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
            complete(first, true)
            val items = observe().first()
            assertEquals(listOf("Second", "First"), items.map { it.title })
            assertTrue(items.last().completed)
        }

    @Test
    fun deletedTodoMovesToTrashAndCanBeRestored() =
        runTest {
            val id = add("Temporary")
            delete(id)
            assertTrue(observe().first().isEmpty())
            assertEquals(listOf(id), repository.observeDeleted().first().map { it.id })
            restore(id)
            assertEquals(listOf(id), observe().first().map { it.id })
        }

    @Test
    fun dueDateCanBeSetAndCleared() =
        runTest {
            val id = add("Pay rent")
            setDue(id, "2026-12-31", "09:00")
            assertEquals("2026-12-31", observe().first().single().dueDate)
            setDue(id, null)
            assertEquals(null, observe().first().single().dueDate)
        }

    @Test
    fun dueTimeWithoutDateIsRejected() =
        runTest {
            val id = add("Call back")
            assertFailsWith<IllegalArgumentException> { setDue(id, null, "09:00") }
        }

    @Test
    fun dueDatesSortBeforeTodosWithoutDueDate() =
        runTest {
            val first = add("First")
            val second = add("Second")

            setDue(second, "2026-12-31", "09:00")
            setDue(first, "2027-12-31", "09:00")

            val items = observe().first()
            assertEquals(listOf("Second", "First"), items.map { it.title })
        }
}
