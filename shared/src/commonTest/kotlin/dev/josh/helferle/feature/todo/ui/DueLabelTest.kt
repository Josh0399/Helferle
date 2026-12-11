package dev.josh.helferle.feature.todo.ui

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlin.test.Test
import kotlin.test.assertEquals

class DueLabelTest {
    // A Friday.
    private val today = LocalDate(2026, 12, 11)

    private fun label(
        date: LocalDate,
        time: LocalTime? = null,
    ) = dueLabel(date, time, today)

    @Test
    fun relativeDaysUseWords() {
        assertEquals(DueLabel("Today", DueUrgency.TODAY), label(today))
        assertEquals(DueLabel("Tomorrow", DueUrgency.UPCOMING), label(LocalDate(2026, 12, 12)))
        assertEquals(DueLabel("Yesterday", DueUrgency.OVERDUE), label(LocalDate(2026, 12, 10)))
    }

    @Test
    fun thisWeekUsesWeekday() {
        assertEquals("Mon", label(LocalDate(2026, 12, 14)).text)
    }

    @Test
    fun laterDatesShowMonthAndDay() {
        assertEquals("Dec 24", label(LocalDate(2026, 12, 24)).text)
        assertEquals("Jan 3, 2027", label(LocalDate(2027, 1, 3)).text)
    }

    @Test
    fun olderDatesAreOverdue() {
        assertEquals(DueLabel("Nov 2", DueUrgency.OVERDUE), label(LocalDate(2026, 11, 2)))
    }

    @Test
    fun timeIsAppended() {
        assertEquals("Today · 09:00", label(today, LocalTime(9, 0)).text)
    }
}
