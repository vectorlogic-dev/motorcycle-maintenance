package com.motocare.app.ui.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import android.net.Uri
import com.motocare.app.backup.BackupPreview
import com.motocare.app.backup.BackupRepository
import com.motocare.app.data.repository.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val preferences: PreferencesRepository,
    private val backups: BackupRepository,
) : ViewModel() {
    private val mutableRestoreState = kotlinx.coroutines.flow.MutableStateFlow(OnboardingRestoreState())
    val restoreState = mutableRestoreState.asStateFlow()

    fun startEmpty() = viewModelScope.launch { preferences.finishOnboarding() }

    fun previewRestore(uri: Uri) = viewModelScope.launch {
        mutableRestoreState.value = OnboardingRestoreState(working = true)
        mutableRestoreState.value = runCatching {
            OnboardingRestoreState(preview = backups.inspectBackup(uri), pendingUri = uri)
        }.getOrElse { OnboardingRestoreState(message = it.message ?: "Could not read this backup", isError = true) }
    }

    fun dismissPreview() { mutableRestoreState.value = OnboardingRestoreState() }

    fun restoreSelected() = viewModelScope.launch {
        val current = mutableRestoreState.value
        val uri = current.pendingUri ?: return@launch
        val kind = current.preview?.kind ?: return@launch
        mutableRestoreState.value = current.copy(working = true)
        runCatching { backups.restoreBackup(uri, kind) }
            .onSuccess { preferences.finishOnboarding() }
            .onFailure { mutableRestoreState.value = OnboardingRestoreState(message = it.message ?: "Restore failed", isError = true) }
    }
}

data class OnboardingRestoreState(
    val working: Boolean = false,
    val preview: BackupPreview? = null,
    val pendingUri: Uri? = null,
    val message: String? = null,
    val isError: Boolean = false,
)
