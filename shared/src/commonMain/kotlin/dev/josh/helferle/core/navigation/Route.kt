package dev.josh.helferle.core.navigation

/**
 * One screen of the app. Each route can be written as a short string, so the back stack
 * survives rotation and process death (Compose saves strings without extra setup).
 */
sealed interface Route {
    data object Start : Route

    data object Todo : Route

    fun encode(): String =
        when (this) {
            Start -> "start"
            Todo -> "todo"
        }

    companion object {
        /** Unknown strings (for example from an older app version) fall back to the start screen. */
        fun decode(value: String): Route =
            when (value) {
                "todo" -> Todo
                else -> Start
            }
    }
}
