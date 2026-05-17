package com.forgeandfable.ui.screens.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.domain.model.ScraperStatus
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
        _uiState.value = _uiState.value.copy(isTorBoxEnabled = enabled)
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(existing.copy(torBoxEnabled = enabled))
        }
    }

    fun deleteProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                scraperConfigRepository.delete(providerId)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(error = "Failed to delete provider")
            }
        }
    }

    fun retryProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                scraperConfigRepository.setStatus(providerId, ScraperStatus.ACTIVE)
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(error = "Failed to retry provider")
            }
        }
    }
}
