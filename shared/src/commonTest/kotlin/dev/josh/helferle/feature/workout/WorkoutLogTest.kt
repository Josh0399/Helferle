package dev.josh.helferle.feature.workout

import dev.josh.helferle.feature.workout.domain.Exercise
import dev.josh.helferle.feature.workout.domain.Note
import dev.josh.helferle.feature.workout.domain.NoteKind
import dev.josh.helferle.feature.workout.domain.Session
import dev.josh.helferle.feature.workout.domain.SessionExercise
import dev.josh.helferle.feature.workout.domain.WorkoutLog
import dev.josh.helferle.feature.workout.domain.WorkoutRows
import dev.josh.helferle.feature.workout.domain.WorkoutSet
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun millis(date: LocalDate) = date.atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds()

private fun session(
    id: String,
    date: LocalDate,
) = Session(id, null, "Day $id", millis(date), millis(date) + 45 * 60_000)

private fun set(
    id: String,
    parent: String,
    reps: Long,
    kg: Double,
    warmup: Boolean = false,
) = WorkoutSet(id, null, parent, id.hashCode().toDouble(), reps, kg, null, true, null, null, warmup)

private fun note(
    id: String,
    date: LocalDate,
    body: String,
    kind: NoteKind = NoteKind.JOURNAL,
    owner: String? = null,
) = Note(id, null, kind, owner, "BJJ", body, millis(date))

internal val sampleRows =
    WorkoutRows(
        exercises = listOf(Exercise("bench", null, "Bankdrücken", null, null)),
        sessions = listOf(session("a", LocalDate(2026, 12, 1)), session("b", LocalDate(2026, 12, 9))),
        sessionExercises =
            listOf(
                SessionExercise("ea", null, "a", "bench", 0.0),
                SessionExercise("eb", null, "b", "bench", 0.0),
            ),
        sets =
            listOf(
                set("1", "ea", reps = 10, kg = 60.0),
                set("2", "eb", reps = 5, kg = 80.0),
                set("3", "eb", reps = 3, kg = 120.0, warmup = true),
            ),
        notes =
            listOf(
                note("n1", LocalDate(2026, 12, 2), "Triangle: Hüfte hoch"),
                note("n2", LocalDate(2026, 12, 8), "Closed guard"),
                note("n3", LocalDate(2026, 12, 9), "Elbows in", NoteKind.SESSION_EXERCISE, "eb"),
            ),
    )

class WorkoutLogTest {
    private val log = WorkoutLog(sampleRows, TimeZone.UTC)

    @Test
    fun sessionsAreNewestFirstAndFilteredByDate() {
        assertEquals(listOf("b", "a"), log.sessions.map { it.id })
        assertEquals(listOf("a"), log.sessions(null, LocalDate(2026, 12, 1)).map { it.id })
        assertEquals(45, log.sessions.first().minutes)
        assertEquals(2, log.sessions.first().sets)
    }

    @Test
    fun weeksStartOnMonday() {
        // Monday 2026-12-14: the sessions were one and two weeks before this one.
        assertEquals(listOf(1, 1, 0), log.sessionsPerWeek(LocalDate(2026, 12, 14), weeks = 3))
    }

    @Test
    fun historyIgnoresWarmupsForTheBestValues() {
        val history = log.exerciseHistory("drück", null, null).single()

        assertEquals(80.0, history.bestWeightKg)
        assertEquals(80.0 * (1 + 5 / 30.0), history.bestOneRepMaxKg!!, absoluteTolerance = 0.001)
        assertEquals(listOf(LocalDate(2026, 12, 9), LocalDate(2026, 12, 1)), history.days.map { it.date })
        assertTrue(log.exerciseHistory("squat", null, null).isEmpty())
    }

    @Test
    fun noteSearchIgnoresCaseAlsoForUmlautsAndNeedsAllWords() {
        assertEquals(listOf("Triangle: Hüfte hoch"), log.notes("HÜFTE triangle").map { it.body })
        assertTrue(log.notes("hüfte guard").isEmpty())
    }

    @Test
    fun exerciseNotesSayWhatTheyAreAbout() {
        val latest = log.notes().first()

        assertEquals("Bankdrücken in Day b", latest.about)
        assertNull(log.notes(kind = NoteKind.JOURNAL).first().about)
        assertEquals(
            listOf("Elbows in"),
            log
                .session("b")!!
                .exercises
                .single()
                .notes,
        )
    }
}
