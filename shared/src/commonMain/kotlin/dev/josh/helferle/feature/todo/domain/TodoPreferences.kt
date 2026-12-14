package dev.josh.helferle.feature.todo.domain

/** How the todo screen is shown. Kept on the device, outside the database. */
interface TodoPreferences {
    /** True sorts each priority group by due date, false shows the order set by dragging. */
    var sortByDate: Boolean
}
