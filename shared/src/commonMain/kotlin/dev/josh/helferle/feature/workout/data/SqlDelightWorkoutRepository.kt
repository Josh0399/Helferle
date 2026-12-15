package dev.josh.helferle.feature.workout.data

import dev.josh.helferle.core.database.HelferleDatabase
import dev.josh.helferle.feature.workout.domain.Exercise
import dev.josh.helferle.feature.workout.domain.Note
import dev.josh.helferle.feature.workout.domain.NoteKind
import dev.josh.helferle.feature.workout.domain.Session
import dev.josh.helferle.feature.workout.domain.SessionExercise
import dev.josh.helferle.feature.workout.domain.WorkoutRepository
import dev.josh.helferle.feature.workout.domain.WorkoutRows
import dev.josh.helferle.feature.workout.domain.WorkoutSet
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext

class SqlDelightWorkoutRepository(
    database: HelferleDatabase,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : WorkoutRepository {
    private val queries = database.workoutQueries

    override suspend fun loadAll(): WorkoutRows = load(includeTrashed = true)

    override suspend fun loadActive(): WorkoutRows = load(includeTrashed = false)

    private suspend fun load(includeTrashed: Boolean): WorkoutRows =
        withContext(dispatcher) {
            fun visible(deletedAt: Long?) = includeTrashed || deletedAt == null
            WorkoutRows(
                exercises =
                    queries.selectAllExercises().executeAsList().filter { visible(it.deleted_at) }.map {
                        Exercise(it.id, it.source_id, it.name, it.category, it.body_parts)
                    },
                sessions =
                    queries.selectAllSessions().executeAsList().filter { visible(it.deleted_at) }.map {
                        Session(it.id, it.source_id, it.name, it.started_at, it.ended_at)
                    },
                sessionExercises =
                    queries.selectAllSessionExercises().executeAsList().filter { visible(it.deleted_at) }.map {
                        SessionExercise(it.id, it.source_id, it.session_id, it.exercise_id, it.sort_key)
                    },
                sets =
                    queries.selectAllSets().executeAsList().filter { visible(it.deleted_at) }.map {
                        WorkoutSet(
                            id = it.id,
                            sourceId = it.source_id,
                            sessionExerciseId = it.session_exercise_id,
                            sortKey = it.sort_key,
                            reps = it.reps,
                            weightKg = it.weight_kg,
                            distance = it.distance,
                            isDistanceMetric = it.is_distance_metric != 0L,
                            kcal = it.kcal,
                            rpe = it.rpe,
                            isWarmup = it.is_warmup != 0L,
                        )
                    },
                notes =
                    queries.selectAllNotes().executeAsList().filter { visible(it.deleted_at) }.map {
                        val kind = NoteKind.valueOf(it.kind)
                        Note(it.id, it.source_id, kind, it.owner_id, it.title, it.body, it.noted_at)
                    },
            )
        }

    override suspend fun hasImportedRows(): Boolean =
        withContext(dispatcher) { queries.hasImportedRows().executeAsOne() }

    override suspend fun save(
        inserts: WorkoutRows,
        updates: WorkoutRows,
        now: Long,
    ) {
        withContext(dispatcher) {
            queries.transaction {
                insert(inserts, now)
                update(updates, now)
            }
        }
    }

    private fun insert(
        rows: WorkoutRows,
        now: Long,
    ) {
        rows.exercises.forEach {
            queries.insertExercise(it.id, it.sourceId, it.name, it.category, it.bodyParts, now, now)
        }
        rows.sessions.forEach {
            queries.insertSession(it.id, it.sourceId, it.name, it.startedAt, it.endedAt, now, now)
        }
        rows.sessionExercises.forEach {
            queries.insertSessionExercise(it.id, it.sourceId, it.sessionId, it.exerciseId, it.sortKey, now, now)
        }
        rows.sets.forEach {
            queries.insertSet(
                it.id,
                it.sourceId,
                it.sessionExerciseId,
                it.sortKey,
                it.reps,
                it.weightKg,
                it.distance,
                it.isDistanceMetric.toLong(),
                it.kcal,
                it.rpe,
                it.isWarmup.toLong(),
                now,
                now,
            )
        }
        rows.notes.forEach {
            queries.insertNote(it.id, it.sourceId, it.kind.name, it.ownerId, it.title, it.body, it.notedAt, now, now)
        }
    }

    private fun update(
        rows: WorkoutRows,
        now: Long,
    ) {
        rows.exercises.forEach {
            queries.updateExercise(it.name, it.category, it.bodyParts, now, it.id)
        }
        rows.sessions.forEach {
            queries.updateSession(it.name, it.startedAt, it.endedAt, now, it.id)
        }
        rows.sessionExercises.forEach {
            queries.updateSessionExercise(it.sessionId, it.exerciseId, it.sortKey, now, it.id)
        }
        rows.sets.forEach {
            queries.updateSet(
                it.sessionExerciseId,
                it.sortKey,
                it.reps,
                it.weightKg,
                it.distance,
                it.isDistanceMetric.toLong(),
                it.kcal,
                it.rpe,
                it.isWarmup.toLong(),
                now,
                it.id,
            )
        }
        rows.notes.forEach {
            queries.updateNote(it.kind.name, it.ownerId, it.title, it.body, it.notedAt, now, it.id)
        }
    }
}

private fun Boolean.toLong(): Long = if (this) 1 else 0
