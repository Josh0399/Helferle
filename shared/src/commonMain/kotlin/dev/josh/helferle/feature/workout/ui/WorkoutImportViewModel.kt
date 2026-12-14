package dev.josh.helferle.feature.workout.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.josh.helferle.feature.workout.strive.ImportSummary
import dev.josh.helferle.feature.workout.strive.NotAStriveBackupException
import dev.josh.helferle.feature.workout.strive.StriveData
import dev.josh.helferle.feature.workout.strive.StriveImport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface ImportState {
    data object Idle : ImportState

    /** A backup is read, but the user still has to agree to overwriting. */
    data class Confirm(
        val data: StriveData,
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
        attempt {
            // Read first, so a wrong file is rejected before the user is asked anything.
            val data = striveImport.read(file)
            if (striveImport.wouldOverwrite()) {
                ImportState.Confirm(data)
            } else {
                ImportState.Done(striveImport.store(data))
            }
        }
    }

    fun confirm() {
        val confirm = mutableState.value as? ImportState.Confirm ?: return
        attempt { ImportState.Done(striveImport.store(confirm.data)) }
    }

    fun cancel() {
        mutableState.value = ImportState.Idle
    }

    private fun attempt(step: suspend () -> ImportState) {
        mutableState.value = ImportState.Running
        viewModelScope.launch {
            mutableState.value =
                try {
                    step()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: NotAStriveBackupException) {
                    ImportState.Failed("This file is not a Strive backup.")
                } catch (_: Exception) {
                    // Storing is one transaction, so a failure leaves the data as it was.
                    ImportState.Failed("The file could not be imported. Nothing was changed.")
                }
        }
    }
}
