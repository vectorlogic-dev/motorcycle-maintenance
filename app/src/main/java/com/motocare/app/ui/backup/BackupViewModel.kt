package com.motocare.app.ui.backup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.motocare.app.backup.BackupRepository
import com.motocare.app.backup.BackupPreview
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BackupUiState(
    val working: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    val preview: BackupPreview? = null,
    val pendingRestoreUri: Uri? = null,
)

@HiltViewModel
class BackupViewModel @Inject constructor(private val repository: BackupRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(BackupUiState())
    val uiState = mutableState.asStateFlow()

    fun portableBackup(uri: Uri) = viewModelScope.launch {
        mutableState.value = BackupUiState(working = true)
        mutableState.value = runCatching {
            val result = repository.writePortable(uri)
            val warning = if (result.missingAttachmentCount > 0) {
                " ${result.missingAttachmentCount} inaccessible attachment(s) could not be copied."
            } else ""
            BackupUiState(message = "Portable backup created with ${result.attachmentCount} attachment(s).$warning")
        }.getOrElse { BackupUiState(message = it.message ?: "Backup failed", isError = true) }
    }

    fun jsonBackup(uri: Uri) = runOperation("Records-only JSON backup created") { repository.writeJson(uri) }

    fun previewRestore(uri: Uri) = viewModelScope.launch {
        mutableState.value = BackupUiState(working = true)
        mutableState.value = runCatching {
            BackupUiState(preview = repository.inspectBackup(uri), pendingRestoreUri = uri)
        }.getOrElse { BackupUiState(message = it.message ?: "Could not read this backup", isError = true) }
    }

    fun dismissPreview() { mutableState.value = BackupUiState() }

    fun restoreSelected() {
        val current = mutableState.value
        val uri = current.pendingRestoreUri ?: return
        val kind = current.preview?.kind ?: return
        runOperation("Backup restored") { repository.restoreBackup(uri, kind) }
    }
    fun export(uri: Uri, table: String) = runOperation("CSV exported") { repository.writeCsv(uri, table) }

    private fun runOperation(success: String, block: suspend () -> Unit) = viewModelScope.launch {
        mutableState.value = BackupUiState(working = true)
        mutableState.value = runCatching { block(); BackupUiState(message = success) }
            .getOrElse { BackupUiState(message = it.message ?: "Operation failed", isError = true) }
    }
}
