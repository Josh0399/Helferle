package dev.josh.helferle.feature.todo.domain

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.Ordered
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.core.model.keysAfterMove
import kotlinx.coroutines.flow.Flow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/**
 * All todo use cases in one place, wired from one repository.
 * The UI and (later) the AI both go through this class, never the repository.
 */
class TodoUseCases(
    repository: TodoRepository,
    ids: IdGenerator,
    time: TimeProvider,
) {
    val observeTodos = ObserveTodos(repository)
    val observeTrash = ObserveTrash(repository)
    val add = AddTodo(repository, ids, time)
    val update = UpdateTodo(repository, time)
    val setCompleted = SetTodoCompleted(repository, time)
    val setDue = SetTodoDue(repository, time)
    val move = MoveTodo(repository, time)
    val delete = DeleteTodo(repository, time)
    val restore = RestoreTodo(repository, time)
    val deleteForever = DeleteTodoForever(repository)
    val emptyTrash = EmptyTrash(repository)
}

class ObserveTodos(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<List<TodoItem>> = repository.observeActive()
}

class ObserveTrash(
    private val repository: TodoRepository,
) {
    operator fun invoke(): Flow<List<TodoItem>> = repository.observeDeleted()
}

/** Drag and drop: puts an open todo right after [afterId] in its priority group, or at its top when null. */
class MoveTodo(
    private val repository: TodoRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        afterId: String?,
    ) {
        val all = repository.loadAll()
        val priority = all.firstOrNull { it.id == id }?.priority ?: return
        val rows =
            all.map {
                val movable = it.priority == priority && !it.completed && it.deletedAt == null
                Ordered(it.id, it.sortKey, movable)
            }
        val keys = keysAfterMove(rows, id, afterId)
        if (keys.isNotEmpty()) repository.setSortKeys(keys, time.nowMillis())
    }
}

class AddTodo(
    private val repository: TodoRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    /** Returns the id of the new todo. */
    suspend operator fun invoke(draft: TodoDraft): String {
        val id = ids.newId()
        repository.insert(id, draft.validated(), time.nowMillis())
        return id
    }
}

class UpdateTodo(
    private val repository: TodoRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        draft: TodoDraft,
    ) = repository.update(id, draft.validated(), time.nowMillis())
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

class SetTodoDue(
    private val repository: TodoRepository,
    private val time: TimeProvider,
) {
    suspend operator fun invoke(
        id: String,
        dueDate: LocalDate?,
        dueTime: LocalTime? = null,
    ) {
        requireTimeHasDate(dueDate, dueTime)
        repository.setDue(id, dueDate, dueTime, time.nowMillis())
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

/**
 * Deletes a todo that is already in the trash, for good. Does nothing for an active todo.
 * The UI must ask for confirmation first (ADR 0006).
 */
class DeleteTodoForever(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke(id: String) = repository.deleteForever(id)
}

/**
 * Deletes everything in the trash, for good. A bulk action: user-triggered from the UI with
 * confirmation only, never exposed to the AI (ADR 0006).
 */
class EmptyTrash(
    private val repository: TodoRepository,
) {
    suspend operator fun invoke() = repository.emptyTrash()
}

/** Trims text, turns blank notes into null and checks the rules every write must follow. */
internal fun TodoDraft.validated(): TodoDraft {
    val cleanTitle = title.trim()
    require(cleanTitle.isNotEmpty()) { "Title must not be blank" }
    requireTimeHasDate(dueDate, dueTime)
    return copy(title = cleanTitle, notes = notes?.trim()?.ifEmpty { null })
}

private fun requireTimeHasDate(
    dueDate: LocalDate?,
    dueTime: LocalTime?,
) = require(dueDate != null || dueTime == null) { "A due time needs a due date" }
