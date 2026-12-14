package dev.josh.helferle.feature.workout.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.workout.domain.ExerciseUse
import dev.josh.helferle.feature.workout.domain.NoteEntry
import dev.josh.helferle.feature.workout.domain.NoteKind
import dev.josh.helferle.feature.workout.domain.SessionSummary
import dev.josh.helferle.feature.workout.domain.WorkoutLog
import dev.josh.helferle.feature.workout.domain.WorkoutUseCases
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil

private const val WEEKS_SHOWN = 12
private const val SESSIONS_SHOWN = 5
private const val EXERCISES_SHOWN = 5
private const val NOTES_SHOWN = 3

data class WorkoutOverview(
    val total: Int,
    val thisMonth: Int,
    /** Null without any session. */
    val daysSinceLast: Int?,
    val perWeek: List<Int>,
    val latest: List<SessionSummary>,
    val topExercises: List<ExerciseUse>,
    val latestNotes: List<NoteEntry>,
    val noteCount: Int,
    val isEmpty: Boolean,
)

fun WorkoutLog.overview(today: LocalDate): WorkoutOverview =
    WorkoutOverview(
        total = sessions.size,
        thisMonth = sessions.count { it.date.year == today.year && it.date.month == today.month },
        daysSinceLast = sessions.firstOrNull()?.date?.daysUntil(today),
        perWeek = sessionsPerWeek(today, WEEKS_SHOWN),
        latest = sessions.take(SESSIONS_SHOWN),
        topExercises = exerciseUse().take(EXERCISES_SHOWN),
        latestNotes = notes(kind = NoteKind.JOURNAL).take(NOTES_SHOWN),
        noteCount = noteCount,
        isEmpty = isEmpty,
    )

class WorkoutViewModel(
    private val workouts: WorkoutUseCases,
    private val today: () -> LocalDate,
) : ViewModel() {
    private val mutableState = MutableStateFlow<WorkoutOverview?>(null)

    /** Null while loading. */
    val state: StateFlow<WorkoutOverview?> = mutableState.asStateFlow()

    /** Called when the screen is shown and after an import. */
    fun refresh() {
        viewModelScope.launch { mutableState.value = workouts.log().overview(today()) }
    }
}
