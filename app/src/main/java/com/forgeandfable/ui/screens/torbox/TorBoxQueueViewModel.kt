package com.forgeandfable.ui.screens.torbox

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.repository.TorBoxRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class TorBoxQueueUiState(
    val isLoading: Boolean = true,
    val items: List<TorBoxQueueStatusItem> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class TorBoxQueueViewModel @Inject constructor(
    private val torBoxRepository: TorBoxRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TorBoxQueueUiState())
    val uiState: StateFlow<TorBoxQueueUiState> = _uiState.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val downloadsDeferred = async { torBoxRepository.fetchRawTorrents() }
            val queuedDeferred = async { torBoxRepository.fetchQueuedDownloads() }
            val downloads = downloadsDeferred.await()
            val queued = queuedDeferred.await()

            val error = downloads.exceptionOrNull()?.message
                ?: queued.exceptionOrNull()?.message

            _uiState.value = if (error != null) {
                _uiState.value.copy(isLoading = false, error = error)
            } else {
                TorBoxQueueUiState(
                    isLoading = false,
                    items = TorBoxQueueStatusMapper.map(
                        downloads = downloads.getOrThrow(),
                        queued = queued.getOrThrow(),
                    ),
                )
            }
        }
    }
}
