package dev.josh.helferle.feature.todo.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.todo.domain.TodoDraft
import dev.josh.helferle.feature.todo.domain.TodoItem
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

data class TodoUiState(
    val open: List<TodoItem> = emptyList(),
    val completed: List<TodoItem> = emptyList(),
    val trash: List<TodoItem> = emptyList(),
    val today: LocalDate? = null,
    val loading: Boolean = true,
)

class TodoViewModel(
    private val todos: TodoUseCases,
    private val today: () -> LocalDate,
) : ViewModel() {
    val state: StateFlow<TodoUiState> =
        combine(todos.observeTodos(), todos.observeTrash()) { active, trash ->
            val (completed, open) = active.partition { it.completed }
            TodoUiState(
                open = open,
                completed = completed,
                trash = trash,
                today = today(),
                loading = false,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), TodoUiState())

    /** Quick add from the input field. Blank input is ignored. */
    fun add(title: String) {
        if (title.isNotBlank()) perform { todos.add(TodoDraft(title)) }
    }

    fun update(
        id: String,
        draft: TodoDraft,
    ) = perform { todos.update(id, draft) }

    fun setCompleted(
        id: String,
        completed: Boolean,
    ) = perform { todos.setCompleted(id, completed) }

    fun delete(id: String) = perform { todos.delete(id) }

    fun restore(id: String) = perform { todos.restore(id) }

    fun deleteForever(id: String) = perform { todos.deleteForever(id) }

    fun emptyTrash() = perform { todos.emptyTrash() }

    private fun perform(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    private companion object {
        // Keeps the database flows alive during short pauses such as screen rotation.
        const val STOP_TIMEOUT_MS = 5_000L
    }
}
