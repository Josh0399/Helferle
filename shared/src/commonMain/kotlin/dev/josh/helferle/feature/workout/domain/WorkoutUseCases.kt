package dev.josh.helferle.feature.workout.domain

import kotlinx.datetime.TimeZone

class WorkoutUseCases(
    private val repository: WorkoutRepository,
    private val zone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** The log as it is now, without what is in the trash. */
    suspend fun log(): WorkoutLog = WorkoutLog(repository.loadActive(), zone())
}
