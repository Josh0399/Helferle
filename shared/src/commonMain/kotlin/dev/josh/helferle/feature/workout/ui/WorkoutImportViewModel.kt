package dev.josh.helferle.feature.workout.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.workout.strive.ImportSummary
import dev.josh.helferle.feature.workout.strive.NotAStriveBackupException
import dev.josh.helferle.feature.workout.strive.StriveImport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState

    /** A file is picked, but the user still has to agree to overwriting. */
    data class Confirm(
        val file: String,
    ) : ImportState

    data object Running : ImportState

    data class Done(
        val summary: ImportSummary,
    ) : ImportState

    data class Failed(
        val message: String,
    ) : ImportState
}

class WorkoutImportViewModel(
    private val striveImport: StriveImport,
) : ViewModel() {
    private val mutableState = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = mutableState.asStateFlow()

    fun filePicked(file: String?) {
        if (file == null || mutableState.value == ImportState.Running) return
        mutableState.value = ImportState.Running
        viewModelScope.launch {
            if (striveImport.wouldOverwrite()) {
                mutableState.value = ImportState.Confirm(file)
            } else {
                run(file)
            }
        }
    }

    fun confirm() {
        val confirm = mutableState.value as? ImportState.Confirm ?: return
        mutableState.value = ImportState.Running
        viewModelScope.launch { run(confirm.file) }
    }

    fun cancel() {
        mutableState.value = ImportState.Idle
    }

    private suspend fun run(file: String) {
        mutableState.value =
            try {
                ImportState.Done(striveImport.import(file))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: NotAStriveBackupException) {
                ImportState.Failed("This file is not a Strive backup.")
            } catch (_: Exception) {
                // The import is one transaction, so a failure leaves the data as it was.
                ImportState.Failed("The file could not be imported. Nothing was changed.")
            }
    }
}
