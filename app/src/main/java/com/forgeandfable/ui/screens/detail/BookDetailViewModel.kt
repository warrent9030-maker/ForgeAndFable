package com.forgeandfable.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.domain.scraper.ScraperEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SourceResult(
    val scraperName: String,
    val items: List<LibraryItemEntity>,
    val error: String? = null,
)

data class BookDetailUiState(
    val item: LibraryItemEntity? = null,
    val isLoading: Boolean = true,
    val sources: List<SourceResult> = emptyList(),
    val sourcesLoading: Boolean = false,
)

@HiltViewModel
class BookDetailViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val scraperConfigRepository: ScraperConfigRepository,
    private val scraperEngine: ScraperEngine,
    private val selectedItemHolder: SelectedItemHolder,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BookDetailUiState())
    val uiState: StateFlow<BookDetailUiState> = _uiState.asStateFlow()

    /**
     * Load an existing library item by ID, then search active scrapers
     * for sources matching this book.
     */
    fun loadItem(itemId: Long) {
        viewModelScope.launch {
            _uiState.value = BookDetailUiState(isLoading = true)

            // 1. Try loading from library (it's a saved item)
            val item = libraryRepository.getById(itemId)
            if (item != null) {
                _uiState.value = _uiState.value.copy(
                    item = item,
                    isLoading = false,
                )
                searchSources(item)
                return@launch
            }

            // 2. Fall back to the shared holder (search result, not yet in library)
            val pendingItem = selectedItemHolder.item
            if (pendingItem != null) {
                selectedItemHolder.item = null // consume
                _uiState.value = _uiState.value.copy(
                    item = pendingItem,
                    isLoading = false,
                )
                searchSources(pendingItem)
                return@launch
            }

            // 3. Nothing found
            _uiState.value = BookDetailUiState(isLoading = false)
        }
    }

    /**
     * Run all active scrapers against this book's title + author
     * to populate the Sources section.
     */
    private suspend fun searchSources(item: LibraryItemEntity) {
        _uiState.value = _uiState.value.copy(sourcesLoading = true)

        val activeScrapers = scraperConfigRepository.observeActive().first()

        val sourceResults = activeScrapers.map { scraper ->
            val query = listOfNotNull(
                item.title,
                item.author.takeIf { it.isNotBlank() },
            ).joinToString(" ")
            val result = scraperEngine.search(scraper, query)
            result.fold(
                onSuccess = { items ->
                    SourceResult(scraperName = scraper.name, items = items)
                },
                onFailure = { error ->
                    SourceResult(
                        scraperName = scraper.name,
                        items = emptyList(),
                        error = error.message,
                    )
                },
            )
        }

        _uiState.value = _uiState.value.copy(
            sources = sourceResults,
            sourcesLoading = false,
        )
    }
}
