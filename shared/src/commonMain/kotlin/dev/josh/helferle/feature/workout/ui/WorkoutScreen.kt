package dev.josh.helferle.feature.workout.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.core.ui.BackButton
import dev.josh.helferle.feature.workout.domain.ExerciseUse
import dev.josh.helferle.feature.workout.domain.NoteEntry
import dev.josh.helferle.feature.workout.domain.SessionSummary
import dev.josh.helferle.feature.workout.domain.formatKg
import dev.josh.helferle.feature.workout.strive.StriveFiles
import kotlinx.datetime.LocalDate
import kotlinx.datetime.number

private val CHART_HEIGHT = 96.dp
private val EMPTY_BAR = 4.dp

/** A read-only look at the training, and the place to import it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkoutScreen(
    viewModel: WorkoutViewModel,
    importViewModel: WorkoutImportViewModel?,
    files: StriveFiles?,
    onBack: () -> Unit,
) {
    val overview by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { viewModel.refresh() }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Workout") }, navigationIcon = { BackButton(onBack) }) },
    ) { innerPadding ->
        val data = overview ?: return@Scaffold
        // Not lazy on purpose: the import's dialog and file picker live in its card, and a lazy list
        // drops cards that are off screen, for example after turning the phone.
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (data.isEmpty) {
                EmptyHint()
            } else {
                StatRow(data)
                Rhythm(data.perWeek)
                if (data.latest.isNotEmpty()) LatestSessions(data.latest)
                if (data.topExercises.isNotEmpty()) TopExercises(data.topExercises)
                if (data.latestNotes.isNotEmpty()) LatestNotes(data.latestNotes, data.noteCount)
            }
            if (importViewModel != null && files != null) {
                Section("Import") {
                    WorkoutImportSection(importViewModel, files, onImported = viewModel::refresh)
                }
            }
        }
    }
}

@Composable
private fun EmptyHint() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("No workouts yet", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Import a backup from Strive to see your training here and ask about it in the chat.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StatRow(data: WorkoutOverview) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Stat("${data.total}", "workouts", Modifier.weight(1f))
        Stat("${data.thisMonth}", "this month", Modifier.weight(1f))
        Stat(data.daysSinceLast?.let(::daysAgo) ?: "-", "last one", Modifier.weight(1f))
    }
}

@Composable
private fun Stat(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** One bar per week, the current week on the right. */
@Composable
private fun Rhythm(perWeek: List<Int>) {
    val highest = perWeek.maxOrNull()?.coerceAtLeast(1) ?: 1
    Section("Last ${perWeek.size} weeks") {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Workouts per week: ${perWeek.joinToString()}" },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            perWeek.forEachIndexed { index, count ->
                Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$count", style = MaterialTheme.typography.labelSmall)
                    val color =
                        when {
                            count == 0 -> MaterialTheme.colorScheme.outlineVariant
                            index == perWeek.lastIndex -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.primary
                        }
                    Box(
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .height(if (count == 0) EMPTY_BAR else CHART_HEIGHT * (count.toFloat() / highest))
                                .background(color, RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)),
                    )
                }
            }
        }
    }
}

@Composable
private fun LatestSessions(sessions: List<SessionSummary>) {
    Section("Recent workouts") {
        sessions.forEachIndexed { index, session ->
            if (index > 0) HorizontalDivider()
            val duration = session.minutes?.let { " · $it min" }.orEmpty()
            Entry(
                title = session.name.ifBlank { "Workout" },
                detail = "${session.date.label()}$duration",
                value = "${session.exercises} ex · ${session.sets} sets",
            )
        }
    }
}

@Composable
private fun TopExercises(exercises: List<ExerciseUse>) {
    Section("Most trained") {
        exercises.forEachIndexed { index, exercise ->
            if (index > 0) HorizontalDivider()
            Entry(
                title = exercise.name,
                detail = "${exercise.sessions} workouts",
                value = exercise.bestWeightKg?.let { "best ${formatKg(it)} kg" }.orEmpty(),
            )
        }
    }
}

@Composable
private fun Entry(
    title: String,
    detail: String,
    value: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Text(value, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun LatestNotes(
    notes: List<NoteEntry>,
    total: Int,
) {
    Section("Latest notes ($total in total)") {
        notes.forEachIndexed { index, note ->
            if (index > 0) HorizontalDivider()
            Column {
                Text(
                    "${note.title.ifBlank { "Note" }} · ${note.date.label()}",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    note.body.trim(),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun daysAgo(days: Int): String =
    when {
        days <= 0 -> "today"
        days == 1 -> "1 day"
        else -> "$days days"
    }

private fun LocalDate.label(): String =
    "${day.toString().padStart(2, '0')}.${month.number.toString().padStart(2, '0')}.$year"
