package dev.josh.helferle.feature.workout.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.josh.helferle.feature.workout.strive.ImportSummary
import dev.josh.helferle.feature.workout.strive.StriveFiles

private const val IMPORT_NOTICE =
    "Reads workouts, exercises and notes from a Strive backup file. It stays on this device."

private const val OVERWRITE_NOTICE =
    "Workouts and notes from an earlier import get the values of this file again, " +
        "so changes you made to them here are lost. Deleted entries stay in the trash."

/** The import block on the settings screen, until workouts have their own screen. */
@Composable
fun WorkoutImportSection(
    viewModel: WorkoutImportViewModel,
    files: StriveFiles,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickFile = files.rememberPicker(viewModel::filePicked)

    HorizontalDivider()
    Text("Workout data", style = MaterialTheme.typography.titleMedium)
    Text(IMPORT_NOTICE, style = MaterialTheme.typography.bodyMedium)
    OutlinedButton(onClick = pickFile, enabled = state != ImportState.Running) { Text("Import Strive backup") }

    when (val current = state) {
        ImportState.Idle -> {}

        ImportState.Running -> {
            CircularProgressIndicator()
        }

        is ImportState.Confirm -> {
            AlertDialog(
                onDismissRequest = viewModel::cancel,
                title = { Text("Import again?") },
                text = { Text(OVERWRITE_NOTICE) },
                confirmButton = { TextButton(onClick = viewModel::confirm) { Text("Import") } },
                dismissButton = { TextButton(onClick = viewModel::cancel) { Text("Cancel") } },
            )
        }

        is ImportState.Done -> {
            Text(current.summary.describe())
        }

        is ImportState.Failed -> {
            Text(current.message, color = MaterialTheme.colorScheme.error)
        }
    }
}

private fun ImportSummary.describe(): String =
    buildString {
        append("Imported $workouts workouts, $sets sets and $notes notes. ")
        append("$added entries added, $updated updated.")
        if (skipped > 0) append(" $skipped incomplete entries skipped.")
    }
