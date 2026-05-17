package com.forgeandfable.ui.screens.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.scraper.ScraperEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DiscoverUiState(
    val torBoxItems: List<TorBoxTorrent> = emptyList(),
    val torBoxLoading: Boolean = false,
    val torBoxEnabled: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<LibraryItemEntity> = emptyList(),
    val searchLoading: Boolean = false,
    val addedItemId: String? = null,       // flash feedback
    val activeScrapers: List<ScraperConfigEntity> = emptyList(),
)

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val torBoxRepository: TorBoxRepository,
    private val scraperConfigRepository: ScraperConfigRepository,
    private val libraryRepository: LibraryRepository,
    private val scraperEngine: ScraperEngine,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    init {
        // Observe active scrapers
        viewModelScope.launch {
            scraperConfigRepository.observeActive().collect { scrapers ->
                _uiState.value = _uiState.value.copy(activeScrapers = scrapers)
            }
        }
    }

    /** Load TorBox torrents into the browseable list. */
    fun loadTorBoxItems() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(torBoxLoading = true)
            val result = torBoxRepository.fetchMyLibrary()
            // We fetch the raw torrent list for display, not auto-import
            result.fold(
                onSuccess = { /* already handled via raw torrent list */ },
                onFailure = { /* silently fail - TorBox may not be configured */ },
            )
            _uiState.value = _uiState.value.copy(
                torBoxEnabled = true,
                torBoxLoading = false,
            )
        }
    }

    /** Actually fetch raw TorBox torrent list via the API directly. */
    fun fetchTorBoxTorrents() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(torBoxLoading = true)
            val torrents = torBoxRepository.fetchRawTorrents()
            torrents.fold(
                onSuccess = { list ->
                    _uiState.value = _uiState.value.copy(
                        torBoxItems = list,
                        torBoxLoading = false,
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(torBoxLoading = false)
                },
            )
        }
    }

    /** Add a single TorBox torrent to the local library. */
    fun addTorrentToLibrary(torrent: TorBoxTorrent) {
        viewModelScope.launch {
            val items = torBoxRepository.mapTorrentToItems(torrent)
            var added = false
            items.forEach { item ->
                val existing = libraryRepository.findBySource(
                    item.source.name,
                    item.sourceId,
                )
                if (existing == null) {
                    libraryRepository.insert(item)
                    added = true
                }
            }
            if (added) {
                _uiState.value = _uiState.value.copy(
                    addedItemId = "${torrent.id}",
                )
                // Clear the flash after 2s
                kotlinx.coroutines.delay(2000)
                _uiState.value = _uiState.value.copy(addedItemId = null)
            }
        }
    }

    /** Search via active custom scrapers. */
    fun searchScrapers(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        if (query.length < 3) {
            _uiState.value = _uiState.value.copy(searchResults = emptyList())
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(searchLoading = true)
            val results = mutableListOf<LibraryItemEntity>()
            for (scraper in _uiState.value.activeScrapers) {
                val scraperResult = scraperEngine.search(scraper, query)
                scraperResult.onSuccess { items ->
                    results.addAll(items)
                }
            }
            _uiState.value = _uiState.value.copy(
                searchResults = results,
                searchLoading = false,
            )
        }
    }

    /** Add a single search result to the library. */
    fun addSearchResultToLibrary(item: LibraryItemEntity) {
        viewModelScope.launch {
            val existing = libraryRepository.findBySource(
                item.source.name, item.sourceId
            )
            if (existing == null) {
                libraryRepository.insert(item)
                _uiState.value = _uiState.value.copy(addedItemId = item.sourceId)
                kotlinx.coroutines.delay(2000)
                _uiState.value = _uiState.value.copy(addedItemId = null)
            }
        }
    }

    /** Toggle whether TorBox items are shown. */
    fun setTorBoxEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(torBoxEnabled = enabled)
        if (enabled) fetchTorBoxTorrents()
    }
}
