package dev.josh.helferle.feature.todo.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoItem
import dev.josh.helferle.feature.todo.domain.TodoPriority
import dev.josh.helferle.feature.todo.domain.TodoRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** Dates and times are stored as ISO strings ("2026-12-31", "09:00"), so they sort correctly as text. */
class SqlDelightTodoRepository(
    database: HelferleDatabase,
    // IO, not Default: SQLite calls block their thread, and Default is sized for CPU work only.
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : TodoRepository {
    private val queries = database.todoQueries

    override fun observeActive(): Flow<List<TodoItem>> =
        queries
            .selectActiveTodos(::mapTodo)
            .asFlow()
            .mapToList(dispatcher)

    override fun observeDeleted(): Flow<List<TodoItem>> =
        queries
            .selectDeletedTodos(::mapTodo)
            .asFlow()
            .mapToList(dispatcher)

    override suspend fun loadAll(): List<TodoItem> =
        withContext(dispatcher) { queries.selectAllTodos(::mapTodo).executeAsList() }

    override suspend fun setSortKeys(
        keys: Map<String, Double>,
        now: Long,
    ) = write {
        queries.transaction {
            keys.forEach { (id, key) -> queries.setSortKey(sort_key = key, updated_at = now, id = id) }
        }
    }

    override suspend fun insert(
        id: String,
        draft: TodoDraft,
        now: Long,
    ) = write {
        queries.insertTodo(
            id = id,
            title = draft.title,
            notes = draft.notes,
            due_date = draft.dueDate?.toString(),
            due_time = draft.dueTime?.toString(),
            priority = draft.priority.level.toLong(),
            created_at = now,
            updated_at = now,
        )
    }

    override suspend fun update(
        id: String,
        draft: TodoDraft,
        now: Long,
    ) = write {
        queries.updateTodo(
            title = draft.title,
            notes = draft.notes,
            due_date = draft.dueDate?.toString(),
            due_time = draft.dueTime?.toString(),
            priority = draft.priority.level.toLong(),
            updated_at = now,
            id = id,
        )
    }

    override suspend fun setCompleted(
        id: String,
        completedAt: Long?,
        now: Long,
    ) = write {
        queries.setCompleted(completedAt, now, id)
    }

    override suspend fun setDue(
        id: String,
        dueDate: LocalDate?,
        dueTime: LocalTime?,
        now: Long,
    ) = write {
        queries.setDue(dueDate?.toString(), dueTime?.toString(), now, id)
    }

    override suspend fun softDelete(
        id: String,
        now: Long,
    ) = write {
        queries.softDeleteTodo(now, now, id)
    }

    override suspend fun restore(
        id: String,
        now: Long,
    ) = write {
        queries.restoreTodo(now, id)
    }

    override suspend fun deleteForever(id: String) = write { queries.deleteTrashedTodo(id) }

    override suspend fun emptyTrash() = write { queries.deleteAllTrashedTodos() }

    /** Runs a write off the main thread. Unit return keeps the generated query results out of the API. */
    private suspend fun write(block: () -> Unit) = withContext(dispatcher) { block() }
}

private fun mapTodo(
    id: String,
    title: String,
    notes: String?,
    dueDate: String?,
    dueTime: String?,
    completedAt: Long?,
    priority: Long,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
    sortKey: Double,
): TodoItem =
    TodoItem(
        id = id,
        title = title,
        notes = notes,
        dueDate = dueDate?.let(LocalDate::parse),
        dueTime = dueTime?.let(LocalTime::parse),
        priority = TodoPriority.fromLevel(priority.toInt()),
        completedAt = completedAt,
        createdAt = createdAt,
        updatedAt = updatedAt,
        deletedAt = deletedAt,
        sortKey = sortKey,
    )
