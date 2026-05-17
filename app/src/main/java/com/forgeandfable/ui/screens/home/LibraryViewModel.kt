package com.forgeandfable.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val items: List<LibraryWithProgress> = emptyList(),
    val inProgressItems: List<LibraryWithProgress> = emptyList(),
    val isLoading: Boolean = true,
    val filterMediaType: String? = null, // null = all, "AUDIOBOOK", "EBOOK"
    val searchQuery: String = "",
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            libraryRepository.observeAll().collect { items ->
                val inProgress = items.filter { wp ->
                    wp.progress != null && !wp.progress.isCompleted
                }
                _uiState.value = _uiState.value.copy(
                    items = items,
                    inProgressItems = inProgress,
                    isLoading = false,
                )
            }
        }
    }

    fun setFilter(mediaType: String?) {
        _uiState.value = _uiState.value.copy(filterMediaType = mediaType)
    }

    fun setSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }
}
