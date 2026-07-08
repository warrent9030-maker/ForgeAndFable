package com.forgeandfable.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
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
    val isSearching: Boolean = false,
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null

    fun onQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(query = query)
        searchJob?.cancel()
        if (query.length < 2) {
            _uiState.value = _uiState.value.copy(localResults = emptyList())
            return
        }
        searchJob = viewModelScope.launch {
            kotlinx.coroutines.delay(300)
            search(query)
        }
    }

    private suspend fun search(query: String) {
        _uiState.value = _uiState.value.copy(isSearching = true)
        try {
            val local = libraryRepository.search(query)
            local.first().let { results ->
                _uiState.value = _uiState.value.copy(
                    localResults = results,
                    isSearching = false,
                )
            }
        } catch (e: Exception) {
            // Audit fix B24: was silently swallowed. Now logs the
            // exception so search failures show up in logcat and can be
            // diagnosed without reproducing in person.
            android.util.Log.w("SearchViewModel", "Search failed", e)
            _uiState.value = _uiState.value.copy(isSearching = false)
        }
    }

    fun clearResults() {
        _uiState.value = SearchUiState()
    }
}
