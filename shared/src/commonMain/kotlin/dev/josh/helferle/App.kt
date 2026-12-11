package dev.josh.helferle

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.core.model.RandomIdGenerator
import dev.josh.helferle.core.model.SystemTimeProvider
import dev.josh.helferle.feature.todo.data.SqlDelightTodoRepository
import dev.josh.helferle.feature.todo.domain.TodoUseCases
import dev.josh.helferle.feature.todo.ui.TodoScreen
import dev.josh.helferle.feature.todo.ui.TodoViewModel
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn
import kotlin.time.Clock

/** App root. Wiring is manual for now (no DI framework), like a small hand-written Spring config. */
@Composable
fun App(database: HelferleDatabase) {
    MaterialTheme {
        val todoViewModel =
            viewModel {
                TodoViewModel(
                    todos = TodoUseCases(SqlDelightTodoRepository(database), RandomIdGenerator, SystemTimeProvider),
                    today = { Clock.System.todayIn(TimeZone.currentSystemDefault()) },
                )
            }
        TodoScreen(todoViewModel)
    }
}
