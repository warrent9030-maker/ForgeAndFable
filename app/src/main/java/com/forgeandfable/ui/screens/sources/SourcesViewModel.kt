package com.forgeandfable.ui.screens.sources

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.TorBoxRepository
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
    val isSyncing: Boolean = false,
    val syncResult: String? = null,
    val error: String? = null,
)

@HiltViewModel
class SourcesViewModel @Inject constructor(
    private val scraperConfigRepository: ScraperConfigRepository,
    private val torBoxRepository: TorBoxRepository,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SourcesUiState())
    val uiState: StateFlow<SourcesUiState> = _uiState.asStateFlow()

    init {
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
        if (enabled) {
            syncTorBox()
        }
    }

    /** Fetch the user's TorBox library and save to Room. */
    fun syncTorBox() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSyncing = true, syncResult = null, error = null)
            val result = torBoxRepository.fetchMyLibrary()
            result.fold(
                onSuccess = { items ->
                    var added = 0
                    var updated = 0
                    items.forEach { item ->
                        val existing = libraryRepository.findBySource(
                            item.source.name,
                            item.sourceId,
                        )
                        if (existing == null) {
                            libraryRepository.insert(item)
                            added++
                        } else {
                            libraryRepository.update(item.copy(id = existing.id))
                            updated++
                        }
                    }
                    _uiState.value = _uiState.value.copy(
                        isSyncing = false,
                        syncResult = "Synced: $added new, $updated updated",
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        isSyncing = false,
                        error = "Sync failed: ${error.message}",
                    )
                },
            )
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

    fun clearStatus() {
        _uiState.value = _uiState.value.copy(syncResult = null, error = null)
    }
}
