package com.forgeandfable.ui.screens.realdebrid

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.repository.RealDebridRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class RealDebridQueueUiState(
    val isLoading: Boolean = true,
    val items: List<RealDebridQueueStatusItem> = emptyList(),
    val error: String? = null,
)

@HiltViewModel
class RealDebridQueueViewModel @Inject constructor(
    private val realDebridRepository: RealDebridRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(RealDebridQueueUiState())
    val uiState: StateFlow<RealDebridQueueUiState> = _uiState.asStateFlow()

    init {
        loadQueue()
    }

    fun refresh() {
        loadQueue()
    }

    private fun loadQueue() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, error = null)
            val result = realDebridRepository.fetchTorrents()
            result.fold(
                onSuccess = { torrents ->
                    _uiState.value = RealDebridQueueUiState(
                        isLoading = false,
                        items = RealDebridQueueStatusMapper.map(torrents),
                    )
                },
                onFailure = { throwable ->
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        error = throwable.message ?: "Failed to load Real-Debrid queue",
                    )
                },
            )
        }
    }
}
