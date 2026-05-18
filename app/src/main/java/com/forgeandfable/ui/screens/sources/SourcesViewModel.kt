package com.forgeandfable.ui.screens.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.domain.scraper.ScraperConfigImporter
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SourcesUiState(
    val isLoading: Boolean = true,
    val providers: List<ScraperConfigEntity> = emptyList(),
    val isTorBoxEnabled: Boolean = false,
    val error: String? = null,
    val inputError: String? = null,
    val successMessage: String? = null,
    val deletedProviderMessage: String? = null,
)

@HiltViewModel
class SourcesViewModel @Inject constructor(
    private val scraperConfigRepository: ScraperConfigRepository,
    private val userSettingsDao: UserSettingsDao,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SourcesUiState())
    val uiState: StateFlow<SourcesUiState> = _uiState.asStateFlow()

    init {
        // Load persisted settings
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            _uiState.value = _uiState.value.copy(
                isTorBoxEnabled = settings.torBoxEnabled,
            )
        }
        // Observe scrapers
        viewModelScope.launch {
            scraperConfigRepository.observeAll().collect { providers ->
                _uiState.value = _uiState.value.copy(
                    providers = providers,
                    isLoading = false,
                )
            }
        }
    }

    fun toggleTorBox(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(
            isTorBoxEnabled = enabled,
            error = null,
            successMessage = if (enabled) "TorBox enabled" else "TorBox disabled",
        )
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(existing.copy(torBoxEnabled = enabled))
        }
    }

    fun addProvider(input: String): Boolean {
        return when (val result = ScraperConfigImporter.buildConfig(input)) {
            is ScraperConfigImporter.ImportResult.Invalid -> {
                _uiState.value = _uiState.value.copy(
                    inputError = result.reason,
                    error = null,
                    successMessage = null,
                    deletedProviderMessage = null,
                )
                false
            }
            is ScraperConfigImporter.ImportResult.Valid -> {
                viewModelScope.launch {
                    try {
                        scraperConfigRepository.add(result.config)
                        _uiState.value = _uiState.value.copy(
                            inputError = null,
                            error = null,
                            successMessage = "Added ${result.config.name}",
                            deletedProviderMessage = null,
                        )
                    } catch (e: Exception) {
                        _uiState.value = _uiState.value.copy(
                            inputError = null,
                            error = "Failed to add provider: ${e.message ?: "unknown error"}",
                            successMessage = null,
                            deletedProviderMessage = null,
                        )
                    }
                }
                true
            }
        }
    }

    fun deleteProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                val provider = scraperConfigRepository.getById(providerId)
                scraperConfigRepository.delete(providerId)
                val providerName = provider?.name ?: "Provider"
                _uiState.value = _uiState.value.copy(
                    error = null,
                    successMessage = null,
                    deletedProviderMessage = "$providerName deleted",
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = "Failed to delete provider",
                    successMessage = null,
                    deletedProviderMessage = null,
                )
            }
        }
    }

    fun retryProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                scraperConfigRepository.setStatus(providerId, ScraperStatus.ACTIVE)
                _uiState.value = _uiState.value.copy(
                    error = null,
                    successMessage = "Provider marked active",
                    deletedProviderMessage = null,
                )
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    error = "Failed to retry provider",
                    successMessage = null,
                    deletedProviderMessage = null,
                )
            }
        }
    }

    fun clearMessages() {
        _uiState.value = _uiState.value.copy(
            error = null,
            inputError = null,
            successMessage = null,
            deletedProviderMessage = null,
        )
    }
}
