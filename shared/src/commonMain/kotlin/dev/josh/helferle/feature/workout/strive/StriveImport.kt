package dev.josh.helferle.feature.workout.strive

import dev.josh.helferle.core.model.IdGenerator
import dev.josh.helferle.core.model.TimeProvider
import dev.josh.helferle.feature.workout.domain.WorkoutRepository
import dev.josh.helferle.feature.workout.domain.WorkoutRows

/** What the user gets told after an import. Counts are of the whole file, except where named. */
data class ImportSummary(
    val workouts: Int,
    val sets: Int,
    val notes: Int,
    val added: Int,
    val updated: Int,
    val skipped: Int,
)

/** Reads a Strive backup and stores it. Everything happens on the device. */
class StriveImport(
    private val files: StriveFiles,
    private val repository: WorkoutRepository,
    private val ids: IdGenerator,
    private val time: TimeProvider,
) {
    /** True if an earlier import left rows that a new one would overwrite. */
    suspend fun wouldOverwrite(): Boolean = repository.hasImportedRows()

    /** Reads the file and stores nothing. Throws [NotAStriveBackupException] for any other file. */
    suspend fun read(file: String): StriveData = files.read(file) { it.readStrive() }

    suspend fun import(file: String): ImportSummary = store(read(file))

    suspend fun store(strive: StriveData): ImportSummary {
        val changes = mergeStrive(strive, repository.loadAll(), ids)
        repository.save(changes.inserts, changes.updates, time.nowMillis())
        return ImportSummary(
            workouts = strive.sessions.size,
            sets = strive.sets.size,
            notes = strive.notes.size,
            added = changes.inserts.rowCount(),
            updated = changes.updates.rowCount(),
            skipped = changes.skipped,
        )
    }
}

private fun WorkoutRows.rowCount(): Int =
    exercises.size + sessions.size + sessionExercises.size + sets.size + notes.size
