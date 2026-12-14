package dev.josh.helferle.feature.todo.data

import android.content.Context
import dev.josh.helferle.feature.todo.domain.TodoPreferences

class AndroidTodoPreferences(
    context: Context,
) : TodoPreferences {
    private val prefs = context.getSharedPreferences("helferle_todo", Context.MODE_PRIVATE)

    // By date is the default: it is how the list looked before manual ordering.
    override var sortByDate: Boolean
        get() = prefs.getBoolean(SORT_BY_DATE, true)
        set(value) = prefs.edit().putBoolean(SORT_BY_DATE, value).apply()

    private companion object {
        const val SORT_BY_DATE = "sort_by_date"
    }
}
