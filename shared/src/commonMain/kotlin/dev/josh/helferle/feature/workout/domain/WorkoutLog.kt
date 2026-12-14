package dev.josh.helferle.feature.workout.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

private const val MILLIS_PER_MINUTE = 60_000L
private const val DAYS_PER_WEEK = 7
private const val EPLEY_DIVISOR = 30.0

/** Above this, an estimated one rep maximum says little. */
private const val MAX_REPS_FOR_ESTIMATE = 12

data class SessionSummary(
    val id: String,
    val name: String,
    val date: LocalDate,
    val minutes: Long?,
    val exercises: Int,
    val sets: Int,
)

data class LoggedExercise(
    val name: String,
    val sets: List<WorkoutSet>,
    val notes: List<String>,
)

data class SessionDetail(
    val summary: SessionSummary,
    val exercises: List<LoggedExercise>,
    val notes: List<String>,
)

data class ExerciseUse(
    val name: String,
    val sessions: Int,
    val bestWeightKg: Double?,
)

data class ExerciseDay(
    val date: LocalDate,
    val sets: List<WorkoutSet>,
)

data class ExerciseHistory(
    val name: String,
    val bestWeightKg: Double?,
    val bestOneRepMaxKg: Double?,
    /** Newest first. */
    val days: List<ExerciseDay>,
)

data class NoteEntry(
    val date: LocalDate,
    val kind: NoteKind,
    val title: String,
    val body: String,
    /** The session or exercise the note belongs to, null for the journal. */
    val about: String?,
)

/**
 * Everything that can be asked about the workouts, for the screen and the AI alike (ADR 0005).
 * A personal log is a few thousand rows, so it is all in memory and needs no special queries.
 */
class WorkoutLog(
    private val rows: WorkoutRows,
    private val zone: TimeZone,
) {
    private val sessionsById = rows.sessions.associateBy { it.id }
    private val exercisesById = rows.exercises.associateBy { it.id }
    private val exercisesBySession =
        rows.sessionExercises.groupBy { it.sessionId }.mapValues { entry -> entry.value.sortedBy { it.sortKey } }
    private val setsByExercise =
        rows.sets.groupBy { it.sessionExerciseId }.mapValues { entry -> entry.value.sortedBy { it.sortKey } }
    private val sessionExercisesById = rows.sessionExercises.associateBy { it.id }
    private val notesByOwner = rows.notes.filter { it.ownerId != null }.groupBy { it.ownerId }

    /** Newest first. */
    val sessions: List<SessionSummary> =
        rows.sessions.sortedByDescending { it.startedAt }.map(::summarize)

    val noteCount = rows.notes.size

    val isEmpty = rows.sessions.isEmpty() && rows.notes.isEmpty()

    fun sessions(
        from: LocalDate?,
        to: LocalDate?,
    ): List<SessionSummary> = sessions.filter { it.date.isWithin(from, to) }

    fun session(id: String): SessionDetail? {
        val session = sessionsById[id] ?: return null
        val exercises =
            exercisesBySession[id].orEmpty().map { entry ->
                LoggedExercise(
                    name = exerciseName(entry.exerciseId),
                    sets = setsByExercise[entry.id].orEmpty(),
                    notes = notesByOwner[entry.id].orEmpty().map { it.body },
                )
            }
        return SessionDetail(summarize(session), exercises, notesByOwner[id].orEmpty().map { it.body })
    }

    /** How many sessions were done in each of the last [weeks] weeks (Monday first), oldest first. */
    fun sessionsPerWeek(
        today: LocalDate,
        weeks: Int,
    ): List<Int> {
        val monday = today.minus(today.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)
        return (weeks - 1 downTo 0).map { back ->
            val start = monday.minus(back * DAYS_PER_WEEK, DateTimeUnit.DAY)
            sessions.count { it.date >= start && it.date.toEpochDays() < start.toEpochDays() + DAYS_PER_WEEK }
        }
    }

    /** Most used first. */
    fun exerciseUse(): List<ExerciseUse> =
        rows.sessionExercises
            .filter { it.sessionId in sessionsById }
            .groupBy { it.exerciseId }
            .map { (exerciseId, entries) ->
                ExerciseUse(
                    name = exerciseName(exerciseId),
                    sessions = entries.map { it.sessionId }.distinct().size,
                    bestWeightKg = bestWeight(entries.flatMap { setsByExercise[it.id].orEmpty() }),
                )
            }.sortedByDescending { it.sessions }

    /** All trained exercises whose name contains [query]. */
    fun exerciseHistory(
        query: String,
        from: LocalDate?,
        to: LocalDate?,
    ): List<ExerciseHistory> =
        rows.sessionExercises
            .filter { it.sessionId in sessionsById }
            .filter { exerciseName(it.exerciseId).contains(query.trim(), ignoreCase = true) }
            .groupBy { it.exerciseId }
            .mapNotNull { (exerciseId, entries) ->
                val days =
                    entries
                        .groupBy { it.sessionId }
                        .map { (sessionId, inSession) ->
                            ExerciseDay(
                                date = dateOf(sessionsById.getValue(sessionId).startedAt),
                                sets = inSession.flatMap { setsByExercise[it.id].orEmpty() },
                            )
                        }.filter { it.date.isWithin(from, to) }
                        .sortedByDescending { it.date }
                if (days.isEmpty()) {
                    null
                } else {
                    val sets = days.flatMap { it.sets }
                    ExerciseHistory(exerciseName(exerciseId), bestWeight(sets), bestOneRepMax(sets), days)
                }
            }.sortedByDescending { it.days.size }

    /** Newest first. Every word of [query] has to appear in the title, the text or what it is about. */
    fun notes(
        query: String? = null,
        from: LocalDate? = null,
        to: LocalDate? = null,
        kind: NoteKind? = null,
    ): List<NoteEntry> {
        val words = query.orEmpty().split(' ').filter { it.isNotBlank() }
        return rows.notes
            .filter { kind == null || it.kind == kind }
            .sortedByDescending { it.notedAt }
            .map { NoteEntry(dateOf(it.notedAt), it.kind, it.title, it.body, about(it)) }
            .filter { note ->
                val text = "${note.title}\n${note.body}\n${note.about.orEmpty()}"
                note.date.isWithin(from, to) && words.all { text.contains(it, ignoreCase = true) }
            }
    }

    private fun summarize(session: Session): SessionSummary {
        val exercises = exercisesBySession[session.id].orEmpty()
        val millis = session.endedAt?.minus(session.startedAt)
        return SessionSummary(
            id = session.id,
            name = session.name,
            date = dateOf(session.startedAt),
            minutes = millis?.takeIf { it > 0 }?.div(MILLIS_PER_MINUTE),
            exercises = exercises.size,
            sets = exercises.sumOf { setsByExercise[it.id].orEmpty().size },
        )
    }

    private fun about(note: Note): String? =
        when (note.kind) {
            NoteKind.JOURNAL -> {
                null
            }

            NoteKind.SESSION -> {
                sessionsById[note.ownerId]?.name
            }

            NoteKind.EXERCISE -> {
                exercisesById[note.ownerId]?.name
            }

            NoteKind.SESSION_EXERCISE -> {
                sessionExercisesById[note.ownerId]?.let {
                    "${exerciseName(it.exerciseId)} in ${sessionsById[it.sessionId]?.name.orEmpty()}"
                }
            }
        }

    private fun exerciseName(id: String): String = exercisesById[id]?.name ?: "Unknown exercise"

    private fun dateOf(millis: Long): LocalDate = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone).date

    private fun bestWeight(sets: List<WorkoutSet>): Double? =
        sets.filterNot { it.isWarmup }.mapNotNull { it.weightKg?.takeIf { kg -> kg > 0 } }.maxOrNull()

    /** Epley's formula. */
    private fun bestOneRepMax(sets: List<WorkoutSet>): Double? =
        sets
            .filterNot { it.isWarmup }
            .mapNotNull { set ->
                val weight = set.weightKg?.takeIf { it > 0 } ?: return@mapNotNull null
                val reps = set.reps?.takeIf { it in 1..MAX_REPS_FOR_ESTIMATE } ?: return@mapNotNull null
                if (reps == 1L) weight else weight * (1 + reps / EPLEY_DIVISOR)
            }.maxOrNull()
}

private fun LocalDate.isWithin(
    from: LocalDate?,
    to: LocalDate?,
): Boolean = (from == null || this >= from) && (to == null || this <= to)
