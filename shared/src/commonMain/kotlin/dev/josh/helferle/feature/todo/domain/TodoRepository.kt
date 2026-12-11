package dev.josh.helferle.feature.todo.domain

import kotlinx.coroutines.flow.Flow

interface TodoRepository {
    fun observeActive(): Flow<List<TodoItem>>

    fun observeDeleted(): Flow<List<TodoItem>>

    suspend fun insert(
        item: TodoItem,
        now: Long,
    )

    suspend fun setCompleted(
        id: String,
        completedAt: Long?,
        now: Long,
    )

    suspend fun setDue(
        id: String,
        dueDate: String?,
        dueTime: String?,
        now: Long,
    )

    suspend fun softDelete(
        id: String,
        now: Long,
    )

    suspend fun restore(
        id: String,
        now: Long,
    )
}
