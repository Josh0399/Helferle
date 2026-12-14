package dev.josh.helferle.feature.todo.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** A todo as stored. Timestamps are UTC epoch milliseconds (ADR 0003). */
data class TodoItem(
    val id: String,
    val title: String,
    val notes: String?,
    val dueDate: LocalDate?,
    val dueTime: LocalTime?,
    val priority: TodoPriority,
    val completedAt: Long?,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long?,
    /** Position in the manual order; smaller is further up. */
    val sortKey: Double = 0.0,
) {
    val completed: Boolean get() = completedAt != null

    fun toDraft() = TodoDraft(title, notes, dueDate, dueTime, priority)
}

/** The fields a user (or later the AI) can set when adding or editing a todo. */
data class TodoDraft(
    val title: String,
    val notes: String? = null,
    val dueDate: LocalDate? = null,
    val dueTime: LocalTime? = null,
    val priority: TodoPriority = TodoPriority.NONE,
)

/** Stored as [level] in the database, so never reorder these entries. */
enum class TodoPriority(
    val level: Int,
) {
    NONE(0),
    LOW(1),
    MEDIUM(2),
    HIGH(3),
    ;

    companion object {
        fun fromLevel(level: Int): TodoPriority = entries.firstOrNull { it.level == level } ?: NONE
    }
}
