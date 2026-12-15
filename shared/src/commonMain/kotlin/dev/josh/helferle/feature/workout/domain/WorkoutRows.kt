package dev.josh.helferle.feature.workout.domain

// The stored workout data. `sourceId` is the id in an imported backup, null for rows made here.
// Timestamps of the rows themselves (created, updated, deleted) stay in the database for now.

data class Exercise(
    val id: String,
    val sourceId: String?,
    val name: String,
    val category: String?,
    val bodyParts: String?,
)

data class Session(
    val id: String,
    val sourceId: String?,
    val name: String,
    val startedAt: Long,
    val endedAt: Long?,
)

/** One exercise inside a session. */
data class SessionExercise(
    val id: String,
    val sourceId: String?,
    val sessionId: String,
    val exerciseId: String,
    val sortKey: Double,
)

data class WorkoutSet(
    val id: String,
    val sourceId: String?,
    val sessionExerciseId: String,
    val sortKey: Double,
    val reps: Long?,
    val weightKg: Double?,
    /** As entered. The unit depends on the exercise, so it is not converted. */
    val distance: Double?,
    val isDistanceMetric: Boolean,
    val kcal: Double?,
    val rpe: Double?,
    val isWarmup: Boolean,
)

enum class NoteKind {
    /** Stands on its own, like a training diary entry. */
    JOURNAL,

    /** Belongs to a session. */
    SESSION,

    /** Belongs to one exercise of one session. */
    SESSION_EXERCISE,

    /** Belongs to an exercise in general. */
    EXERCISE,
}

data class Note(
    val id: String,
    val sourceId: String?,
    val kind: NoteKind,
    /** Id of the session, session exercise or exercise, depending on [kind]. Null for the journal. */
    val ownerId: String?,
    val title: String,
    val body: String,
    val notedAt: Long,
)

data class WorkoutRows(
    val exercises: List<Exercise> = emptyList(),
    val sessions: List<Session> = emptyList(),
    val sessionExercises: List<SessionExercise> = emptyList(),
    val sets: List<WorkoutSet> = emptyList(),
    val notes: List<Note> = emptyList(),
)
