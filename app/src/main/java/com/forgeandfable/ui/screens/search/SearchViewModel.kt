package com.forgeandfable.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.search.LibrarySearchTiming
import com.forgeandfable.security.SensitiveDataRedactor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val localResults: List<LibraryItemEntity> = emptyList(),
    val isSearching: Boolean = false,
    val history: List<String> = emptyList(),
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val searchHistoryStore: SearchHistoryStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState(history = searchHistoryStore.history.value))
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            searchHistoryStore.history.collect { history ->
                _uiState.value = _uiState.value.copy(history = history)
            }
        }
    }

    fun onQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(query = query)
        searchJob?.cancel()
        val normalized = SearchHistoryPolicy.normalize(query)
        if (!SearchHistoryPolicy.isMeaningful(normalized)) {
            _uiState.value = _uiState.value.copy(
                localResults = emptyList(),
                isSearching = false,
            )
            return
        }
        searchJob = viewModelScope.launch {
            delay(LibrarySearchTiming.DEBOUNCE_MS)
            search(normalized)
        }
    }

    fun submitSearch() {
        runCommittedSearch(_uiState.value.query)
    }

    fun onHistorySelected(query: String) {
        runCommittedSearch(query)
    }

    fun onResultSelected() {
        val query = SearchHistoryPolicy.normalize(_uiState.value.query)
        if (SearchHistoryPolicy.isMeaningful(query)) searchHistoryStore.add(query)
    }

    fun removeHistory(query: String) {
        searchHistoryStore.remove(query)
    }

    fun clearHistory() {
        searchHistoryStore.clear()
    }

    private fun runCommittedSearch(query: String) {
        val normalized = SearchHistoryPolicy.normalize(query)
        if (!SearchHistoryPolicy.isMeaningful(normalized)) return
        searchHistoryStore.add(normalized)
        _uiState.value = _uiState.value.copy(query = normalized)
        searchJob?.cancel()
        searchJob = viewModelScope.launch { search(normalized) }
    }

    private suspend fun search(query: String) {
        _uiState.value = _uiState.value.copy(isSearching = true)
        try {
            val results = libraryRepository.search(query).first()
            if (SearchHistoryPolicy.normalize(_uiState.value.query) == query) {
                _uiState.value = _uiState.value.copy(
                    localResults = results,
                    isSearching = false,
                )
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            android.util.Log.w("SearchViewModel", "Search failed: ${SensitiveDataRedactor.describeError(e)}")
            _uiState.value = _uiState.value.copy(isSearching = false)
        }
    }

    fun clearResults() {
        searchJob?.cancel()
        _uiState.value = SearchUiState(history = searchHistoryStore.history.value)
    }
}
