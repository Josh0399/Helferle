package dev.josh.helferle.feature.workout.domain

interface WorkoutRepository {
    /** Every row, also trashed ones. */
    suspend fun loadAll(): WorkoutRows

    /** Without the rows in the trash. */
    suspend fun loadActive(): WorkoutRows

    suspend fun hasImportedRows(): Boolean

    /** Writes both in one transaction: all of it or nothing. Updates leave the trash state alone. */
    suspend fun save(
        inserts: WorkoutRows,
        updates: WorkoutRows,
        now: Long,
    )
}
