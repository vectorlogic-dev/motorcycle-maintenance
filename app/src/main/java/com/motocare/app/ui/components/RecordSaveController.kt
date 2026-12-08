package com.motocare.app.ui.components

import com.motocare.app.domain.model.OdometerCorrectionRequired
import com.motocare.app.domain.model.OdometerValidation.CorrectionRequired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class RecordSaveState(
    val isSaving: Boolean = false,
    val correction: CorrectionRequired? = null,
    val error: String? = null,
)

internal class RecordSaveController(private val scope: CoroutineScope) {
    private val state = MutableStateFlow(RecordSaveState())
    val uiState = state.asStateFlow()
    private var pending: (suspend (CorrectionRequired?) -> Unit)? = null
    private var onSaved: (() -> Unit)? = null

    fun save(onSaved: () -> Unit, write: suspend (CorrectionRequired?) -> Unit) {
        if (state.value.isSaving || state.value.correction != null) return
        pending = write
        this.onSaved = onSaved
        attempt(null)
    }

    fun confirmCorrection() {
        val correction = state.value.correction ?: return
        attempt(correction)
    }

    fun dismissMessage() {
        if (state.value.isSaving) return
        pending = null
        onSaved = null
        state.value = RecordSaveState()
    }

    private fun attempt(acceptedCorrection: CorrectionRequired?) {
        val write = pending ?: return
        state.value = RecordSaveState(isSaving = true)
        scope.launch {
            try {
                write(acceptedCorrection)
            } catch (conflict: OdometerCorrectionRequired) {
                state.value = RecordSaveState(correction = conflict.conflict)
                return@launch
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                dismissAfterFailure()
                return@launch
            }
            val callback = onSaved
            pending = null
            onSaved = null
            state.value = RecordSaveState()
            callback?.invoke()
        }
    }

    private fun dismissAfterFailure() {
        pending = null
        onSaved = null
        state.value = RecordSaveState(error = "Could not save the record. Check the details and try again.")
    }
}
