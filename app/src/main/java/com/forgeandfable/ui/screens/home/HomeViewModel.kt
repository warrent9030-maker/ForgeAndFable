package com.forgeandfable.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.model.ScraperStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * UI State for the Home / Library screen.
 */
data class HomeUiState(
    val isLoading: Boolean = true,
    val providers: List<ScraperConfigEntity> = emptyList(),
    val isTorBoxEnabled: Boolean = false,
    val libraryItemCount: Int = 0,
    val error: String? = null,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val scraperConfigRepository: ScraperConfigRepository,
    private val libraryRepository: LibraryRepository,
    private val torBoxRepository: TorBoxRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    /** Last active progress for the mini-player overlay. */
    var activeProgress: ProgressEntity? = null
        private set

    init {
        // Observe providers
        viewModelScope.launch {
            scraperConfigRepository.observeAll().collect { providers ->
                _uiState.update { it.copy(providers = providers) }
            }
        }

        // Observe active progress
        viewModelScope.launch {
            libraryRepository.observeLastActive().collect { progress ->
                activeProgress = progress
            }
        }
    }

    /**
     * Load initial data — called once from the composable.
     */
    fun loadInitialData() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = false) }
        }
    }

    /**
     * Toggle TorBox connection on/off.
     * In production this would validate the API key first.
     */
    fun toggleTorBox(enabled: Boolean) {
        _uiState.update { it.copy(isTorBoxEnabled = enabled) }
        if (enabled) {
            // Kick off a connectivity check
            viewModelScope.launch {
                // torBoxRepository.checkConnection() — placeholder
            }
        }
    }

    /**
     * Delete a scraper provider by ID.
     */
    fun deleteProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                scraperConfigRepository.delete(providerId)
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Failed to delete provider") }
            }
        }
    }

    /**
     * Retry a failed provider — reset its status to ACTIVE.
     */
    fun retryProvider(providerId: Long) {
        viewModelScope.launch {
            try {
                scraperConfigRepository.setStatus(providerId, ScraperStatus.ACTIVE)
            } catch (e: Exception) {
                _uiState.update { it.copy(error = "Failed to retry provider") }
            }
        }
    }
}
