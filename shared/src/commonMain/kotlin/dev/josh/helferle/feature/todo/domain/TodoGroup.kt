package dev.josh.helferle.feature.todo.domain

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/** The open todos of one priority, in the order they are shown. */
data class TodoGroup(
    val priority: TodoPriority,
    val todos: List<TodoItem>,
)

/** Soonest first; todos without a date or time come last. */
private val BY_DATE =
    compareBy<TodoItem, LocalDate?>(nullsLast()) { it.dueDate }
        .thenBy<TodoItem, LocalTime?>(nullsLast()) { it.dueTime }
        .thenBy { it.createdAt }

private val MANUAL = compareBy<TodoItem> { it.sortKey }.thenBy { it.createdAt }

/** Groups from high to no priority, leaving out the empty ones. */
fun groupTodos(
    open: List<TodoItem>,
    byDate: Boolean,
): List<TodoGroup> {
    val order = if (byDate) BY_DATE else MANUAL
    val byPriority = open.groupBy { it.priority }
    return TodoPriority.entries.reversed().mapNotNull { priority ->
        byPriority[priority]?.let { TodoGroup(priority, it.sortedWith(order)) }
    }
}
