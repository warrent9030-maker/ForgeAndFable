package com.forgeandfable.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.remote.auth.TokenProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val torBoxApiKey: String = "",
    val torBoxEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val fontSize: Int = 16,
    val fontFamily: String = "Inter",
    val autoDownload: Boolean = false,
    val downloadQuality: String = "medium",
    val isSaving: Boolean = false,
    val saveSuccess: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userSettingsDao: UserSettingsDao,
    private val tokenProvider: TokenProvider,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            _uiState.value = SettingsUiState(
                torBoxApiKey = settings.torBoxApiKey,
                torBoxEnabled = settings.torBoxEnabled,
                playbackSpeed = settings.playbackSpeed,
                fontSize = settings.fontSize,
                fontFamily = settings.fontFamily,
                autoDownload = settings.autoDownload,
                downloadQuality = settings.downloadQuality,
            )
        }
    }

    fun updateApiKey(key: String) {
        _uiState.value = _uiState.value.copy(torBoxApiKey = key)
    }

    fun toggleTorBox(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(torBoxEnabled = enabled)
    }

    fun updatePlaybackSpeed(speed: Float) {
        _uiState.value = _uiState.value.copy(playbackSpeed = speed)
    }

    fun updateFontSize(size: Int) {
        _uiState.value = _uiState.value.copy(fontSize = size)
    }

    fun updateFontFamily(family: String) {
        _uiState.value = _uiState.value.copy(fontFamily = family)
    }

    fun toggleAutoDownload(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(autoDownload = enabled)
    }

    fun updateDownloadQuality(quality: String) {
        _uiState.value = _uiState.value.copy(downloadQuality = quality)
    }

    fun saveSettings() {
        val state = _uiState.value
        _uiState.value = state.copy(isSaving = true, error = null)
        viewModelScope.launch {
            try {
                val existing = userSettingsDao.get()
                val entity = (existing ?: UserSettingsEntity()).copy(
                    torBoxApiKey = state.torBoxApiKey,
                    torBoxEnabled = state.torBoxEnabled,
                    playbackSpeed = state.playbackSpeed,
                    fontSize = state.fontSize,
                    fontFamily = state.fontFamily,
                    autoDownload = state.autoDownload,
                    downloadQuality = state.downloadQuality,
                )
                userSettingsDao.upsert(entity)
                // Also save the API key to the encrypted token provider
                if (state.torBoxApiKey.isNotBlank()) {
                    tokenProvider.saveToken(state.torBoxApiKey)
                } else {
                    tokenProvider.clearToken()
                }
                _uiState.value = _uiState.value.copy(isSaving = false, saveSuccess = true)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSaving = false,
                    error = "Failed to save: ${e.message}",
                )
            }
        }
    }

    fun clearSaveConfirmation() {
        _uiState.value = _uiState.value.copy(saveSuccess = false)
    }
}
