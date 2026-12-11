package dev.josh.helferle.feature.todo.ui

import dev.josh.helferle.feature.todo.domain.AddTodo
import dev.josh.helferle.feature.todo.domain.DeleteTodo
import dev.josh.helferle.feature.todo.domain.ObserveTodos
import dev.josh.helferle.feature.todo.domain.SetTodoCompleted
import dev.josh.helferle.feature.todo.domain.TodoItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TodoPresenter(
    observeTodos: ObserveTodos,
    private val addTodo: AddTodo,
    private val setCompleted: SetTodoCompleted,
    private val deleteTodo: DeleteTodo,
    private val scope: CoroutineScope,
) {
    val todos: StateFlow<List<TodoItem>> =
        observeTodos().stateIn(scope, SharingStarted.Eagerly, emptyList())

    fun add(title: String) {
        if (title.isNotBlank()) scope.launch { addTodo(title) }
    }

    fun setCompleted(
        id: String,
        completed: Boolean,
    ) {
        scope.launch { setCompleted.invoke(id, completed) }
    }

    fun delete(id: String) {
        scope.launch { deleteTodo(id) }
    }
}
