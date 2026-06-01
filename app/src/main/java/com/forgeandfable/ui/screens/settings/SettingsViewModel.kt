package com.forgeandfable.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.player.PlaybackSpeedResolver
import com.forgeandfable.domain.player.ResumeRewindResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SettingsUiState(
    val torBoxApiKey: String = "",
    val torBoxEnabled: Boolean = false,
    val realDebridApiKey: String = "",
    val realDebridEnabled: Boolean = false,
    val playbackSpeed: Float = 1.0f,
    val resumeRewindSeconds: Int = ResumeRewindResolver.DEFAULT_SECONDS,
    val fontSize: Int = 16,
    val fontFamily: String = "Inter",
    val allowMobileDataDownloads: Boolean = false,
    val isSaving: Boolean = false,
    val isTestingTorBoxConnection: Boolean = false,
    val isTestingRealDebridConnection: Boolean = false,
    val torBoxConnectionMessage: String? = null,
    val torBoxConnectionError: Boolean = false,
    val realDebridConnectionMessage: String? = null,
    val realDebridConnectionError: Boolean = false,
    val saveSuccess: Boolean = false,
    val error: String? = null,
)

object DebridDownloadProviderSelection {
    fun normalize(torBoxEnabled: Boolean, realDebridEnabled: Boolean): Pair<Boolean, Boolean> =
        if (torBoxEnabled && realDebridEnabled) {
            true to false
        } else {
            torBoxEnabled to realDebridEnabled
        }

    fun toggleTorBox(
        enabled: Boolean,
        currentRealDebridEnabled: Boolean,
    ): Pair<Boolean, Boolean> = enabled to if (enabled) false else currentRealDebridEnabled

    fun toggleRealDebrid(
        enabled: Boolean,
        currentTorBoxEnabled: Boolean,
    ): Pair<Boolean, Boolean> = (if (enabled) false else currentTorBoxEnabled) to enabled
}

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val userSettingsDao: UserSettingsDao,
    private val tokenProvider: TokenProvider,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SettingsUiState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            val normalized = normalizeDownloadProvider(settings)
            if (normalized != settings) {
                userSettingsDao.upsert(normalized)
            }
            _uiState.value = SettingsUiState(
                torBoxApiKey = tokenProvider.getToken().orEmpty(),
                realDebridApiKey = tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).orEmpty(),
                torBoxEnabled = normalized.torBoxEnabled,
                realDebridEnabled = normalized.realDebridEnabled,
                playbackSpeed = PlaybackSpeedResolver.settingsSpeed(normalized.playbackSpeed),
                resumeRewindSeconds = ResumeRewindResolver.settingsSeconds(normalized.resumeRewindSeconds),
                fontSize = normalized.fontSize,
                fontFamily = normalized.fontFamily,
                allowMobileDataDownloads = normalized.allowMobileDataDownloads,
            )
        }
    }

    fun updateApiKey(key: String) {
        _uiState.value = _uiState.value.copy(
            torBoxApiKey = key,
            torBoxConnectionMessage = null,
            torBoxConnectionError = false,
        )
    }

    fun toggleTorBox(enabled: Boolean) {
        val (torBoxEnabled, realDebridEnabled) = DebridDownloadProviderSelection.toggleTorBox(
            enabled = enabled,
            currentRealDebridEnabled = _uiState.value.realDebridEnabled,
        )
        _uiState.value = _uiState.value.copy(
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
        )
    }

    fun updateRealDebridApiKey(key: String) {
        _uiState.value = _uiState.value.copy(
            realDebridApiKey = key,
            realDebridConnectionMessage = null,
            realDebridConnectionError = false,
        )
    }

    fun toggleRealDebrid(enabled: Boolean) {
        val (torBoxEnabled, realDebridEnabled) = DebridDownloadProviderSelection.toggleRealDebrid(
            enabled = enabled,
            currentTorBoxEnabled = _uiState.value.torBoxEnabled,
        )
        _uiState.value = _uiState.value.copy(
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
        )
    }

    fun updatePlaybackSpeed(speed: Float) {
        _uiState.value = _uiState.value.copy(playbackSpeed = PlaybackSpeedResolver.settingsSpeed(speed))
    }

    fun updateResumeRewindSeconds(seconds: Int) {
        _uiState.value = _uiState.value.copy(
            resumeRewindSeconds = ResumeRewindResolver.settingsSeconds(seconds),
        )
    }

    fun updateFontSize(size: Int) {
        _uiState.value = _uiState.value.copy(fontSize = size)
    }

    fun updateFontFamily(family: String) {
        _uiState.value = _uiState.value.copy(fontFamily = family)
    }

    fun toggleAllowMobileDataDownloads(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(allowMobileDataDownloads = enabled)
    }

    fun saveSettings() {
        val state = _uiState.value
        if (state.isTestingTorBoxConnection || state.isTestingRealDebridConnection) return
        _uiState.value = state.copy(isSaving = true, error = null)
        viewModelScope.launch {
            try {
                val existing = userSettingsDao.get()
                val entity = normalizeDownloadProvider((existing ?: UserSettingsEntity()).copy(
                    torBoxEnabled = state.torBoxEnabled,
                    realDebridEnabled = state.realDebridEnabled,
                    playbackSpeed = PlaybackSpeedResolver.settingsSpeed(state.playbackSpeed),
                    resumeRewindSeconds = ResumeRewindResolver.settingsSeconds(state.resumeRewindSeconds),
                    fontSize = state.fontSize,
                    fontFamily = state.fontFamily,
                    allowMobileDataDownloads = state.allowMobileDataDownloads,
                ))
                userSettingsDao.upsert(entity)
                // Also save the API key to the encrypted token provider
                if (state.torBoxApiKey.isNotBlank()) {
                    tokenProvider.saveToken(state.torBoxApiKey)
                } else {
                    tokenProvider.clearToken()
                }
                if (state.realDebridApiKey.isNotBlank()) {
                    tokenProvider.saveToken(DebridProviderKey.REAL_DEBRID, state.realDebridApiKey)
                } else {
                    tokenProvider.clearToken(DebridProviderKey.REAL_DEBRID)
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

    fun testTorBoxConnection() {
        val apiKey = _uiState.value.torBoxApiKey.trim()
        if (apiKey.isBlank()) {
            _uiState.value = _uiState.value.copy(
                torBoxConnectionMessage = "Enter a TorBox API key first",
                torBoxConnectionError = true,
                isTestingTorBoxConnection = false,
                saveSuccess = false,
            )
            return
        }

        if (_uiState.value.isTestingTorBoxConnection) return

        _uiState.value = _uiState.value.copy(
            isTestingTorBoxConnection = true,
            torBoxConnectionMessage = null,
            torBoxConnectionError = false,
            saveSuccess = false,
            error = null,
        )
        viewModelScope.launch {
            val result = torBoxRepository.checkAuth(apiKey)
            _uiState.value = result.fold(
                onSuccess = { verified ->
                    if (verified) {
                        _uiState.value.copy(
                            isTestingTorBoxConnection = false,
                            torBoxConnectionMessage = "TorBox connection verified",
                            torBoxConnectionError = false,
                        )
                    } else {
                        _uiState.value.copy(
                            isTestingTorBoxConnection = false,
                            torBoxConnectionMessage = "TorBox API key is invalid or the connection failed",
                            torBoxConnectionError = true,
                        )
                    }
                },
                onFailure = { throwable ->
                    _uiState.value.copy(
                        isTestingTorBoxConnection = false,
                        torBoxConnectionMessage = torBoxFailureMessage(throwable),
                        torBoxConnectionError = true,
                    )
                },
            )
        }
    }

    fun testRealDebridConnection() {
        val apiKey = _uiState.value.realDebridApiKey.trim()
        if (apiKey.isBlank()) {
            _uiState.value = _uiState.value.copy(
                realDebridConnectionMessage = "Enter a Real-Debrid API token first",
                realDebridConnectionError = true,
                isTestingRealDebridConnection = false,
                saveSuccess = false,
            )
            return
        }

        if (_uiState.value.isTestingRealDebridConnection) return

        _uiState.value = _uiState.value.copy(
            isTestingRealDebridConnection = true,
            realDebridConnectionMessage = null,
            realDebridConnectionError = false,
            saveSuccess = false,
            error = null,
        )
        viewModelScope.launch {
            val result = realDebridRepository.checkAuth(apiKey)
            _uiState.value = result.fold(
                onSuccess = { verified ->
                    if (verified) {
                        _uiState.value.copy(
                            isTestingRealDebridConnection = false,
                            realDebridConnectionMessage = "Real-Debrid connection verified",
                            realDebridConnectionError = false,
                        )
                    } else {
                        _uiState.value.copy(
                            isTestingRealDebridConnection = false,
                            realDebridConnectionMessage = "Real-Debrid API token is invalid",
                            realDebridConnectionError = true,
                        )
                    }
                },
                onFailure = { throwable ->
                    _uiState.value.copy(
                        isTestingRealDebridConnection = false,
                        realDebridConnectionMessage = realDebridFailureMessage(throwable),
                        realDebridConnectionError = true,
                    )
                },
            )
        }
    }

    fun clearSaveConfirmation() {
        _uiState.value = _uiState.value.copy(saveSuccess = false)
    }

    private fun torBoxFailureMessage(throwable: Throwable): String {
        val message = throwable.message.orEmpty()
        return when {
            message.contains("invalid", ignoreCase = true) -> "TorBox API key is invalid"
            message.contains("401") || message.contains("403") -> "TorBox API key is invalid"
            message.isBlank() -> "TorBox connection failed"
            else -> "TorBox connection failed: $message"
        }
    }

    private fun realDebridFailureMessage(throwable: Throwable): String {
        val message = throwable.message.orEmpty()
        return when {
            message.contains("invalid", ignoreCase = true) -> "Real-Debrid API token is invalid"
            message.contains("401") || message.contains("403") -> "Real-Debrid API token is invalid"
            message.isBlank() -> "Real-Debrid connection failed"
            else -> "Real-Debrid connection failed: $message"
        }
    }

    private fun normalizeDownloadProvider(settings: UserSettingsEntity): UserSettingsEntity =
        DebridDownloadProviderSelection.normalize(
            torBoxEnabled = settings.torBoxEnabled,
            realDebridEnabled = settings.realDebridEnabled,
        ).let { (torBoxEnabled, realDebridEnabled) ->
            settings.copy(
                torBoxEnabled = torBoxEnabled,
                realDebridEnabled = realDebridEnabled,
            )
        }
}
