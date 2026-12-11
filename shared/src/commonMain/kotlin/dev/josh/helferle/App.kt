package dev.josh.helferle

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.safeContentPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.SystemTimeProvider
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.todo.domain.AddTodo
import dev.josh.helferle.feature.todo.domain.DeleteTodo
import dev.josh.helferle.feature.todo.domain.ObserveTodos
import dev.josh.helferle.feature.todo.domain.SetTodoCompleted
import dev.josh.helferle.feature.todo.ui.TodoPresenter
import dev.josh.helferle.feature.todo.ui.TodoScreen
import helferle.shared.generated.resources.Res
import helferle.shared.generated.resources.compose_multiplatform
import org.jetbrains.compose.resources.painterResource

@Composable
fun App(database: HelferleDatabase) {
    MaterialTheme {
        val scope = rememberCoroutineScope ()
        val presenter =
            remember(database) {
                val repository = SqlDelightTodoRepository(database)
                TodoPresenter(
                    observeTodos = ObserveTodos(repository),
                    addTodo = AddTodo(repository, RandomIdGenerator, SystemTimeProvider),
                    setCompleted = SetTodoCompleted(repository, SystemTimeProvider),
                    deleteTodo = DeleteTodo(repository, SystemTimeProvider),
                    scope = scope,
                )
            }
        TodoScreen(presenter)
    }
}
