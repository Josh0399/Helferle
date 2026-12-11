package dev.josh.helferle.feature.todo.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider

class ObserveTodos(
    private val repository: TodoRepository,
) {
    operator fun invoke() = repository.observeActive()
}

class AddTodo(
    private val repository: TodoRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        title: String,
        notes: String? = null,
        dueDate: String? = null,
        dueTime: String? = null,
        priority: Int = 0,
    ): String {
        val cleanTitle = title.trim()
        require(cleanTitle.isNotEmpty()) { "Title must not be blank" }
        val item =
            TodoItem(
                id = ids.newId(),
                title = cleanTitle,
                notes = notes?.trim()?.ifEmpty { null },
                dueDate = dueDate,
                dueTime = dueTime,
                completed = false,
                priority = priority,
            )
        repository.insert(item, time.nowMillis())
        return item.id
    }
}

class SetTodoCompleted(
    private val repository: TodoRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        completed: Boolean,
    ) {
        val now = time.nowMillis()
        repository.setCompleted(id, if (completed) now else null, now)
    }
}

class DeleteTodo(
    private val repository: TodoRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.softDelete(id, time.nowMillis())
}

class RestoreTodo(
    private val repository: TodoRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(id: String) = repository.restore(id, time.nowMillis())
}

class SetTodoDue(
    private val repository: TodoRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        dueDate: String?,
        dueTime: String? = null,
    ) {
        require(dueDate != null || dueTime == null) { "A due time needs a due date" }
        repository.setDue(id, dueDate, dueTime, time.nowMillis())
    }
}
