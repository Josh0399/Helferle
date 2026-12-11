package dev.josh.helferle.feature.todo.domain

data class TodoItem(
    val id: String,
    val title: String,
    val notes: String?,
    val dueDate: String?,
    val dueTime: String?,
    val completed: Boolean,
    val priority: Int,
)
