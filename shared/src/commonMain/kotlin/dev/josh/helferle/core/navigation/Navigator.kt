package dev.josh.helferle.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState

/**
 * A small hand-written back stack (ADR 0014). The start screen is always at the bottom.
 * Think of it as a tiny router instead of a framework: push a route to open a screen, pop to go back.
 */
@Stable
class Navigator internal constructor(
    initial: List<Route>,
) {
    private val stack = mutableStateListOf<Route>().apply { addAll(initial.ifEmpty { listOf(Route.Start) }) }

    val current: Route get() = stack.last()

    val canGoBack: Boolean get() = stack.size > 1

    fun navigate(route: Route) {
        if (route != current) stack.add(route)
    }

    /** Shows [route] instead of the current screen, so back does not return to it. */
    fun replace(route: Route) {
        if (canGoBack) stack[stack.lastIndex] = route
    }

    /** Goes back to [route] if it is already open further down, otherwise opens it. */
    fun navigateOrBackTo(route: Route) {
        val index = stack.indexOf(route)
        if (index < 0) return navigate(route)
        while (stack.lastIndex > index) stack.removeAt(stack.lastIndex)
    }

    fun back() {
        if (canGoBack) stack.removeAt(stack.lastIndex)
    }

    internal fun encode(): List<String> = stack.map { it.encode() }

    companion object {
        val Saver =
            listSaver<Navigator, String>(
                save = { it.encode() },
                restore = { saved -> Navigator(saved.map(Route::decode)) },
            )
    }
}

/** Remembers the navigator across rotation and wires the system back button to [Navigator.back]. */
@Composable
fun rememberNavigator(): Navigator {
    val navigator = rememberSaveable(saver = Navigator.Saver) { Navigator(listOf(Route.Start)) }
    NavigationBackHandler(
        state = rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = navigator.canGoBack,
        onBackCompleted = navigator::back,
    )
    return navigator
}
