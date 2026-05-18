package com.forgeandfable.ui.screens.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.OpenLibraryRepository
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
    val selectedItemId: Long? = null,      // for navigation to detail
    val recentlyViewed: List<LibraryItemEntity> = emptyList(),
    val topAudiobooks: List<LibraryItemEntity> = emptyList(),
    val topAudiobooksLoading: Boolean = false,
    val newReleases: List<LibraryItemEntity> = emptyList(),
    val newReleasesLoading: Boolean = false,
)

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val torBoxRepository: TorBoxRepository,
    private val scraperConfigRepository: ScraperConfigRepository,
    private val libraryRepository: LibraryRepository,
    private val scraperEngine: ScraperEngine,
    private val audibleRepository: AudibleRepository,
    private val openLibraryRepository: OpenLibraryRepository,
    private val userSettingsDao: UserSettingsDao,
    private val selectedItemHolder: SelectedItemHolder,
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
        // Load persisted TorBox setting
        viewModelScope.launch {
            val settings = userSettingsDao.get() ?: UserSettingsEntity()
            _uiState.value = _uiState.value.copy(
                torBoxEnabled = settings.torBoxEnabled,
            )
            if (settings.torBoxEnabled) fetchTorBoxTorrents()
        }
        // Load popular first so Discover has useful content before secondary rows.
        loadTopAudiobooks()
    }

    /** Load popular audiobooks from Audible. */
    private fun loadTopAudiobooks() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(topAudiobooksLoading = true)
            audibleRepository.fetchTrending(limit = 20).onSuccess { items ->
                _uiState.value = _uiState.value.copy(topAudiobooks = items)
            }
            _uiState.value = _uiState.value.copy(topAudiobooksLoading = false)
            loadNewReleases()
        }
    }

    /** Load new releases from Audible. */
    private fun loadNewReleases() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(newReleasesLoading = true)
            audibleRepository.fetchNewReleases(limit = 12).onSuccess { items ->
                _uiState.value = _uiState.value.copy(newReleases = items)
            }
            _uiState.value = _uiState.value.copy(newReleasesLoading = false)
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

    /** Update the search query without triggering a search. */
    fun onSearchQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    /** Submit the current search query — triggers search on Enter. */
    fun submitSearch() {
        searchScrapers(_uiState.value.searchQuery)
    }

    /** Search via active custom scrapers, then Audible, then OpenLibrary. */
    private fun searchScrapers(query: String) {
        if (query.length < 3) {
            _uiState.value = _uiState.value.copy(searchResults = emptyList())
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(searchLoading = true)
            val results = mutableListOf<LibraryItemEntity>()

            // 1. Custom scrapers
            for (scraper in _uiState.value.activeScrapers) {
                val scraperResult = scraperEngine.search(scraper, query)
                scraperResult.onSuccess { items -> results.addAll(items) }
            }

            // 2. Audible (always-on)
            audibleRepository.search(query).onSuccess { items ->
                results.addAll(items)
            }

            // 3. OpenLibrary (always-on)
            openLibraryRepository.search(query).onSuccess { items ->
                results.addAll(items)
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

    /** Add a result to recently viewed and navigate to its detail page. */
    fun selectSearchResult(item: LibraryItemEntity) {
        // Store in the shared holder so BookDetailScreen can show it
        selectedItemHolder.item = item
        // Add to recently viewed (avoid duplicates by sourceId)
        val existing = _uiState.value.recentlyViewed.indexOfFirst {
            it.source == item.source && it.sourceId == item.sourceId
        }
        val updatedList = if (existing >= 0) {
            _uiState.value.recentlyViewed.toMutableList().apply {
                removeAt(existing)
                add(0, item)
            }
        } else {
            listOf(item) + _uiState.value.recentlyViewed.take(19)
        }
        _uiState.value = _uiState.value.copy(
            recentlyViewed = updatedList,
            selectedItemId = item.id.takeIf { it > 0 } ?: existing.hashCode().toLong(),
        )
    }

    /** Clear the navigation flag but keep the selected item in the holder. */
    fun clearSelectedItem() {
        _uiState.value = _uiState.value.copy(selectedItemId = null)
    }

    /** Toggle whether TorBox items are shown (persisted). */
    fun setTorBoxEnabled(enabled: Boolean) {
        _uiState.value = _uiState.value.copy(torBoxEnabled = enabled)
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(existing.copy(torBoxEnabled = enabled))
        }
        if (enabled) fetchTorBoxTorrents()
    }
}
