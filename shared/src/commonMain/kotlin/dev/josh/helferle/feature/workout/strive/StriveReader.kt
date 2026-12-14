package dev.josh.helferle.feature.workout.strive

// The rows of a Strive backup that Helferle imports, still with Strive's ids, units and seconds.

data class StriveExercise(
    val id: String,
    val name: String?,
    val category: String?,
    val bodyParts: String?,
)

data class StriveSession(
    val id: String,
    val name: String?,
    val startedAt: Long,
    val endedAt: Long?,
)

data class StriveSessionExercise(
    val id: String,
    val sessionId: String,
    val exerciseId: String,
    val order: Long,
)

data class StriveSet(
    val id: String,
    val sessionExerciseId: String,
    val order: Long,
    val reps: Long?,
    val weight: Double?,
    val isWeightMetric: Boolean,
    val distance: Double?,
    val isDistanceMetric: Boolean,
    val kcal: Double?,
    val rpe: Double?,
    val isWarmup: Boolean,
)

/** Where a note hangs in Strive. */
enum class StriveNoteOwner { NONE, SESSION_EXERCISE, EXERCISE, SESSION_OR_ROUTINE }

data class StriveNote(
    val id: String,
    val owner: StriveNoteOwner,
    val ownerId: String?,
    val title: String,
    val text: String,
    val createdAt: Long,
)

data class StriveData(
    val exercises: List<StriveExercise> = emptyList(),
    val sessions: List<StriveSession> = emptyList(),
    val sessionExercises: List<StriveSessionExercise> = emptyList(),
    val sets: List<StriveSet> = emptyList(),
    val notes: List<StriveNote> = emptyList(),
    /** Only used to title notes that belong to a routine. */
    val routineNames: Map<String, String> = emptyMap(),
)

class NotAStriveBackupException : Exception("Not a Strive backup")

private val REQUIRED_TABLES =
    listOf(
        "exercises",
        "routines",
        "routine_logs",
        "routine_exercise_logs",
        "routine_exercise_set_logs",
        "notes",
        "routine_exercise_notes",
        "routine_notes",
    )

fun SourceDatabase.readStrive(): StriveData {
    val tables = query("SELECT name FROM sqlite_master WHERE type = 'table'") { it.string(0) }.toSet()
    if (!tables.containsAll(REQUIRED_TABLES)) throw NotAStriveBackupException()

    return StriveData(
        exercises = readExercises(),
        sessions = readSessions(),
        sessionExercises = readSessionExercises(),
        sets = readSets(),
        notes = readJournal() + readExerciseNotes() + readRoutineNotes(),
        routineNames =
            query("SELECT id, name FROM routines") { it.string(0)!! to it.string(1).orEmpty() }.toMap(),
    )
}

private fun SourceDatabase.readExercises() =
    // Built-in exercises have a name per language; custom ones may only have one of them.
    query(
        """
        SELECT id,
            COALESCE(NULLIF(TRIM(name_de), ''), NULLIF(TRIM(name_en), ''), NULLIF(TRIM(name_es), ''),
                NULLIF(TRIM(name_fr), ''), NULLIF(TRIM(name_it), ''), NULLIF(TRIM(name_pl), '')),
            category, body_parts
        FROM exercises
        """.trimIndent(),
    ) { StriveExercise(it.string(0)!!, it.string(1), it.string(2), it.string(3)) }

private fun SourceDatabase.readSessions() =
    query("SELECT id, name, COALESCE(started_at, created_at, 0), ended_at FROM routine_logs") {
        StriveSession(it.string(0)!!, it.string(1), it.long(2)!!, it.long(3))
    }

private fun SourceDatabase.readSessionExercises() =
    query("""SELECT id, routine_log_id, exercise_id, "order" FROM routine_exercise_logs""") {
        StriveSessionExercise(it.string(0)!!, it.string(1).orEmpty(), it.string(2).orEmpty(), it.long(3) ?: 0)
    }

private fun SourceDatabase.readSets() =
    query(
        """
        SELECT id, routine_exercise_log_id, "order", reps, weight, is_weight_unit_metric, distance,
            is_distance_unit_metric, kcal, rpe, type
        FROM routine_exercise_set_logs
        """.trimIndent(),
    ) {
        StriveSet(
            id = it.string(0)!!,
            sessionExerciseId = it.string(1).orEmpty(),
            order = it.long(2) ?: 0,
            reps = it.long(3),
            weight = it.double(4),
            isWeightMetric = it.long(5) != 0L,
            distance = it.double(6),
            isDistanceMetric = it.long(7) != 0L,
            kcal = it.double(8),
            rpe = it.double(9),
            isWarmup = it.string(10) == "warmup",
        )
    }

private fun SourceDatabase.readJournal() =
    query("SELECT id, title, note_text, created_at FROM notes") {
        StriveNote(
            id = it.string(0)!!,
            owner = StriveNoteOwner.NONE,
            ownerId = null,
            title = it.string(1).orEmpty(),
            text = it.string(2).orEmpty(),
            createdAt = it.long(3) ?: 0,
        )
    }

private fun SourceDatabase.readExerciseNotes() =
    query("SELECT id, type, owner_id, note, created_at FROM routine_exercise_notes") {
        val owner =
            when (it.string(1)) {
                "log" -> StriveNoteOwner.SESSION_EXERCISE
                "exercise" -> StriveNoteOwner.EXERCISE
                else -> StriveNoteOwner.NONE
            }
        StriveNote(it.string(0)!!, owner, it.string(2), "", it.string(3).orEmpty(), it.long(4) ?: 0)
    }

private fun SourceDatabase.readRoutineNotes() =
    query("SELECT id, owner_id, note, created_at FROM routine_notes") {
        StriveNote(
            id = it.string(0)!!,
            owner = StriveNoteOwner.SESSION_OR_ROUTINE,
            ownerId = it.string(1),
            title = "",
            text = it.string(2).orEmpty(),
            createdAt = it.long(3) ?: 0,
        )
    }
