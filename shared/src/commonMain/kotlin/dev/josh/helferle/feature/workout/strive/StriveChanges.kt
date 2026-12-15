package dev.josh.helferle.feature.workout.strive

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.feature.workout.domain.Exercise
import dev.josh.helferle.feature.workout.domain.Note
import dev.josh.helferle.feature.workout.domain.NoteKind
import dev.josh.helferle.feature.workout.domain.Session
import dev.josh.helferle.feature.workout.domain.SessionExercise
import dev.josh.helferle.feature.workout.domain.WorkoutRows
import dev.josh.helferle.feature.workout.domain.WorkoutSet

private const val KG_PER_POUND = 0.45359237
private const val MILLIS_PER_SECOND = 1000L

/** What an import has to write. Rows that are already the same are in neither list. */
data class StriveChanges(
    val inserts: WorkoutRows,
    val updates: WorkoutRows,
    /** Rows that point to something the file does not contain. */
    val skipped: Int,
)

/**
 * Compares a backup with what is stored, matching by source id (ADR 0021): unknown rows are new,
 * known ones are overwritten with the file's values. Rows made here are never touched.
 */
fun mergeStrive(
    strive: StriveData,
    stored: WorkoutRows,
    ids: IdGenerator,
): StriveChanges {
    val exercises =
        merge(strive.exercises, { it.id }, stored.exercises, { it.sourceId }, { it.id }, ids) { source, id ->
            Exercise(id, source.id, source.name ?: "Unknown exercise", source.category, source.bodyParts)
        }
    val sessions =
        merge(strive.sessions, { it.id }, stored.sessions, { it.sourceId }, { it.id }, ids) { source, id ->
            Session(
                id = id,
                sourceId = source.id,
                name = source.name.orEmpty(),
                startedAt = source.startedAt * MILLIS_PER_SECOND,
                endedAt = source.endedAt?.times(MILLIS_PER_SECOND),
            )
        }
    val sessionExercises =
        merge(
            strive.sessionExercises,
            { it.id },
            stored.sessionExercises,
            { it.sourceId },
            { it.id },
            ids,
        ) { source, id ->
            val sessionId = sessions.idBySource[source.sessionId]
            val exerciseId = exercises.idBySource[source.exerciseId]
            if (sessionId == null || exerciseId == null) {
                null
            } else {
                SessionExercise(id, source.id, sessionId, exerciseId, source.order.toDouble())
            }
        }
    val sets =
        merge(strive.sets, { it.id }, stored.sets, { it.sourceId }, { it.id }, ids) { source, id ->
            sessionExercises.idBySource[source.sessionExerciseId]?.let { sessionExerciseId ->
                WorkoutSet(
                    id = id,
                    sourceId = source.id,
                    sessionExerciseId = sessionExerciseId,
                    sortKey = source.order.toDouble(),
                    reps = source.reps,
                    weightKg = source.weight?.let { if (source.isWeightMetric) it else it * KG_PER_POUND },
                    distance = source.distance,
                    isDistanceMetric = source.isDistanceMetric,
                    kcal = source.kcal,
                    rpe = source.rpe,
                    isWarmup = source.isWarmup,
                )
            }
        }
    // A note whose owner is missing goes to the journal: no text may get lost.
    val notes =
        merge(strive.notes, { it.id }, stored.notes, { it.sourceId }, { it.id }, ids) { source, id ->
            val (kind, ownerId) =
                when (source.owner) {
                    StriveNoteOwner.NONE -> {
                        null
                    }

                    StriveNoteOwner.SESSION_EXERCISE -> {
                        sessionExercises.idBySource[source.ownerId]?.let { NoteKind.SESSION_EXERCISE to it }
                    }

                    StriveNoteOwner.EXERCISE -> {
                        exercises.idBySource[source.ownerId]?.let { NoteKind.EXERCISE to it }
                    }

                    StriveNoteOwner.SESSION_OR_ROUTINE -> {
                        sessions.idBySource[source.ownerId]?.let { NoteKind.SESSION to it }
                    }
                } ?: (NoteKind.JOURNAL to null)
            Note(
                id = id,
                sourceId = source.id,
                kind = kind,
                ownerId = ownerId,
                // Routines are not imported, so their name is kept as the note's title.
                title = source.title.ifEmpty { strive.routineNames[source.ownerId].orEmpty() },
                body = source.text,
                notedAt = source.createdAt * MILLIS_PER_SECOND,
            )
        }

    return StriveChanges(
        inserts =
            WorkoutRows(exercises.new, sessions.new, sessionExercises.new, sets.new, notes.new),
        updates =
            WorkoutRows(
                exercises.changed,
                sessions.changed,
                sessionExercises.changed,
                sets.changed,
                notes.changed,
            ),
        skipped = sessionExercises.skipped + sets.skipped,
    )
}

private class Merged<R>(
    val new: List<R>,
    val changed: List<R>,
    val idBySource: Map<String?, String>,
    val skipped: Int,
)

/** [build] makes the row as it should be stored, or returns null to skip it. */
private fun <S, R : Any> merge(
    source: List<S>,
    sourceId: (S) -> String,
    stored: List<R>,
    storedSourceId: (R) -> String?,
    storedId: (R) -> String,
    ids: IdGenerator,
    build: (S, String) -> R?,
): Merged<R> {
    val known = stored.filter { storedSourceId(it) != null }.associateBy { storedSourceId(it)!! }
    val new = mutableListOf<R>()
    val changed = mutableListOf<R>()
    val idBySource = mutableMapOf<String?, String>()
    var skipped = 0
    for (item in source) {
        val existing = known[sourceId(item)]
        val id = existing?.let(storedId) ?: ids.newId()
        val row = build(item, id)
        if (row == null) {
            skipped++
            continue
        }
        idBySource[sourceId(item)] = id
        if (existing == null) {
            new += row
        } else if (existing != row) {
            changed += row
        }
    }
    return Merged(new, changed, idBySource, skipped)
}
