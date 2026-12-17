package dev.josh.helferle.core.navigation

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NavigatorTest {
    @Test
    fun routesSurviveEncodeAndDecode() {
        val routes =
            listOf(Route.Start, Route.Todo, Route.Workout, Route.ShoppingLists, Route.ShoppingList("3f2a-uuid"))
        routes.forEach { route ->
            assertEquals(route, Route.decode(route.encode()))
        }
    }

    @Test
    fun unknownRouteFallsBackToStart() {
        assertEquals(Route.Start, Route.decode("something-old"))
        assertEquals(Route.Start, Route.decode("shopping/"))
    }

    @Test
    fun foodRoutesSurviveEncodeAndDecode() {
        val day = LocalDate(2026, 12, 17)
        listOf(Route.Food, Route.FoodDay(day), Route.FoodMonth, Route.FoodLibrary).forEach {
            assertEquals(it, Route.decode(it.encode()))
        }
        assertEquals(Route.Start, Route.decode("food-day/nonsense"))
    }

    @Test
    fun replaceKeepsTheStackDepth() {
        val navigator = Navigator(listOf(Route.Start, Route.FoodDay(LocalDate(2026, 12, 17))))
        navigator.replace(Route.FoodDay(LocalDate(2026, 12, 16)))
        navigator.back()
        assertEquals(Route.Start, navigator.current)
    }

    @Test
    fun navigateOrBackToDoesNotOpenAScreenTwice() {
        val day = Route.FoodDay(LocalDate(2026, 12, 17))
        val navigator = Navigator(listOf(Route.Start, day))
        navigator.navigateOrBackTo(Route.Food)
        navigator.navigate(Route.FoodMonth)
        navigator.navigate(day)
        navigator.navigateOrBackTo(Route.Food)
        assertEquals(Route.Food, navigator.current)
        navigator.back()
        assertEquals(day, navigator.current)
    }

    @Test
    fun navigateAndBack() {
        val navigator = Navigator(listOf(Route.Start))
        assertFalse(navigator.canGoBack)

        navigator.navigate(Route.Todo)
        navigator.navigate(Route.Todo) // same screen twice is ignored
        assertEquals(Route.Todo, navigator.current)
        assertEquals(listOf("start", "todo"), navigator.encode())

        navigator.back()
        assertEquals(Route.Start, navigator.current)
        navigator.back() // the start screen is never popped
        assertEquals(Route.Start, navigator.current)
        assertEquals(listOf("start"), navigator.encode())
        assertFalse(navigator.canGoBack)
    }

    @Test
    fun canGoBackOnToolScreen() {
        assertTrue(Navigator(listOf(Route.Start, Route.Todo)).canGoBack)
    }

    @Test
    fun emptyRestoreStartsAtStart() {
        assertEquals(Route.Start, Navigator(emptyList()).current)
    }
}
