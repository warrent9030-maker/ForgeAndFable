package com.forgeandfable.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.model.TorBoxSearchResult
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.TorBoxRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val localResults: List<LibraryItemEntity> = emptyList(),
    val torBoxResults: List<TorBoxSearchResult> = emptyList(),
    val isSearching: Boolean = false,
    val error: String? = null,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val torBoxRepository: TorBoxRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(query = query)
        // Debounce: cancel previous, wait 300ms
        searchJob?.cancel()
        if (query.length < 2) {
            _uiState.value = _uiState.value.copy(localResults = emptyList(), torBoxResults = emptyList())
            return
        }
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            search(query)
        }
    }

    private suspend fun search(query: String) {
        _uiState.value = _uiState.value.copy(isSearching = true, error = null)

        // Local search (always available, instant)
        try {
            val local = libraryRepository.search(query)
            kotlinx.coroutines.flow.first(local).let { results ->
                _uiState.value = _uiState.value.copy(localResults = results)
            }
        } catch (_: Exception) { }

        // TorBox search (network-dependent)
        torBoxRepository.search(query).fold(
            onSuccess = { results ->
                _uiState.value = _uiState.value.copy(torBoxResults = results, isSearching = false)
            },
            onFailure = { e ->
                _uiState.value = _uiState.value.copy(
                    isSearching = false,
                    error = "TorBox: ${e.message}",
                )
            },
        )
    }

    fun clearResults() {
        _uiState.value = SearchUiState()
    }
}
