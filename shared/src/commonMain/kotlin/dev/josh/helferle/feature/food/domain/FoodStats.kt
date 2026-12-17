package dev.josh.helferle.feature.food.domain

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// Overviews over logged entries, in plain Kotlin.

fun List<FoodEntry>.total(): FoodValues = fold(FoodValues(0.0)) { sum, entry -> sum + entry.draft.values }

/** Totals of the days that have at least one entry. */
fun List<FoodEntry>.totalsByDay(): Map<LocalDate, FoodValues> =
    groupBy { it.draft.day }.mapValues { (_, entries) -> entries.total() }

/** Average per tracked day, or null if nothing is tracked. Days without entries do not pull it down. */
fun Map<LocalDate, FoodValues>.average(): FoodValues? =
    if (isEmpty()) null else values.reduce { sum, day -> sum + day } * (1.0 / size)

data class TopFood(
    val name: String,
    val times: Int,
)

fun List<FoodEntry>.topFoods(limit: Int = 5): List<TopFood> =
    groupBy { it.draft.name.lowercase() }
        .values
        .map { TopFood(it.last().draft.name, it.size) }
        .sortedWith(compareByDescending<TopFood> { it.times }.thenBy { it.name.lowercase() })
        .take(limit)

/** The [count] days that end with [last], oldest first. */
fun daysEndingAt(
    last: LocalDate,
    count: Int,
): List<LocalDate> = (count - 1 downTo 0).map { last.plus(DatePeriod(days = -it)) }

fun firstOfMonth(date: LocalDate): LocalDate = LocalDate(date.year, date.month, 1)

fun lastOfMonth(date: LocalDate): LocalDate =
    firstOfMonth(date).plus(DatePeriod(months = 1)).plus(DatePeriod(days = -1))

/** The cells of a calendar month with weeks starting on Monday. Null is an empty cell before the 1st or after the end. */
fun monthCells(date: LocalDate): List<LocalDate?> {
    val first = firstOfMonth(date)
    val leading = first.dayOfWeek.ordinal
    val days = lastOfMonth(date).day
    val cells = List<LocalDate?>(leading) { null } + (0 until days).map { first.plus(DatePeriod(days = it)) }
    return cells + List((7 - cells.size % 7) % 7) { null }
}
