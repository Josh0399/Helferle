package dev.josh.helferle.feature.todo.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.feature.todo.domain.TodoItem
import dev.josh.helferle.feature.todo.domain.TodoRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class SqlDelightTodoRepository(
    database: HelferleDatabase,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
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

    override suspend fun insert(
        item: TodoItem,
        now: Long,
    ) {
        withContext(dispatcher) {
            queries.insertTodo(
                item.id,
                null,
                item.title,
                item.notes,
                item.dueDate,
                item.dueTime,
                item.priority.toLong(),
                now,
                now,
            )
        }
    }

    override suspend fun setCompleted(
        id: String,
        completedAt: Long?,
        now: Long,
    ) {
        withContext(dispatcher) { queries.setCompleted(completedAt, now, id) }
    }

    override suspend fun setDue(
        id: String,
        dueDate: String?,
        dueTime: String?,
        now: Long,
    ) {
        withContext(dispatcher) { queries.setDue(dueDate, dueTime, now, id) }
    }

    override suspend fun softDelete(
        id: String,
        now: Long,
    ) {
        withContext(dispatcher) { queries.softDeleteTodo(now, now, id) }
    }

    override suspend fun restore(
        id: String,
        now: Long,
    ) {
        withContext(dispatcher) { queries.restoreTodo(now, id) }
    }
}

@Suppress("UNUSED_PARAMETER")
private fun mapTodo(
    id: String,
    listId: String?,
    title: String,
    notes: String?,
    dueDate: String?,
    dueTime: String?,
    completedAt: Long?,
    priority: Long,
    createdAt: Long,
    updatedAt: Long,
    deletedAt: Long?,
): TodoItem =
    TodoItem(
        id = id,
        title = title,
        notes = notes,
        dueDate = dueDate,
        dueTime = dueTime,
        completed = completedAt != null,
        priority = priority.toInt(),
    )
