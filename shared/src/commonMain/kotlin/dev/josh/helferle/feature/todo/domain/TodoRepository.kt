package dev.josh.helferle.feature.todo.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

interface TodoRepository {
    fun observeActive(): Flow<List<TodoItem>>

    fun observeDeleted(): Flow<List<TodoItem>>

    suspend fun insert(
        id: String,
        draft: TodoDraft,
        now: Long,
    )

    suspend fun update(
        id: String,
        draft: TodoDraft,
        now: Long,
    )

    suspend fun setCompleted(
        id: String,
        completedAt: Long?,
        now: Long,
    )

    suspend fun setDue(
        id: String,
        dueDate: LocalDate?,
        dueTime: LocalTime?,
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
