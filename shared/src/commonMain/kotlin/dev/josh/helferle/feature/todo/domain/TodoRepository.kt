package dev.josh.helferle.feature.todo.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

interface TodoRepository {
    fun observeActive(): Flow<List<TodoItem>>

    fun observeDeleted(): Flow<List<TodoItem>>

    /** Every todo, completed and trashed ones too, in manual order. */
    suspend fun loadAll(): List<TodoItem>

    /** Writes new positions (todo id to sort key) in one go. */
    suspend fun setSortKeys(
        keys: Map<String, Double>,
        now: Long,
    )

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

    /** Removes the row for good, but only if it is in the trash. */
    suspend fun deleteForever(id: String)

    /** Removes every row in the trash for good. */
    suspend fun emptyTrash()
}
