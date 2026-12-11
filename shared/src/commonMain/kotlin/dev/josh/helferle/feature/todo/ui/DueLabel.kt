package dev.josh.helferle.feature.todo.ui

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil

enum class DueUrgency { OVERDUE, TODAY, UPCOMING }

data class DueLabel(
    val text: String,
    val urgency: DueUrgency,
)

/** Human-friendly due text, e.g. "Today · 09:00", "Tomorrow", "Fri", "Dec 18" or "Jan 3, 2028". */
fun dueLabel(
    date: LocalDate,
    time: LocalTime?,
    today: LocalDate,
): DueLabel {
    val days = today.daysUntil(date)
    val dateText =
        when {
            days == 0 -> "Today"
            days == 1 -> "Tomorrow"
            days == -1 -> "Yesterday"
            days in 2..6 -> date.dayOfWeek.name.shortName()
            date.year == today.year -> "${date.month.name.shortName()} ${date.day}"
            else -> "${date.month.name.shortName()} ${date.day}, ${date.year}"
        }
    val urgency =
        when {
            days < 0 -> DueUrgency.OVERDUE
            days == 0 -> DueUrgency.TODAY
            else -> DueUrgency.UPCOMING
        }
    val text = if (time == null) dateText else "$dateText · $time"
    return DueLabel(text, urgency)
}

/** "DECEMBER" -> "Dec". English only for now; localization comes with resources later. */
private fun String.shortName(): String = take(3).lowercase().replaceFirstChar { it.uppercase() }
