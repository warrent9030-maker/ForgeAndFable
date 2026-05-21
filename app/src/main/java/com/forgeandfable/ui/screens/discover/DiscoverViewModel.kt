package com.forgeandfable.ui.screens.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.OpenLibraryRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.domain.model.MediaType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DiscoverUiState(
    val torBoxItems: List<TorBoxTorrent> = emptyList(),
    val torBoxLoading: Boolean = false,
    val torBoxEnabled: Boolean = false,
    val torBoxError: String? = null,
    val searchQuery: String = "",
    val searchMediaFilter: SearchMediaFilter = SearchMediaFilter.ALL,
    val searchResults: List<LibraryItemEntity> = emptyList(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val addedItemId: String? = null,       // flash feedback
    val selectedItemId: Long? = null,      // for navigation to detail
    val recentlyViewed: List<LibraryItemEntity> = emptyList(),
    val topAudiobooks: List<LibraryItemEntity> = emptyList(),
    val topAudiobooksLoading: Boolean = false,
    val topAudiobooksError: String? = null,
    val newReleases: List<LibraryItemEntity> = emptyList(),
    val newReleasesLoading: Boolean = false,
    val newReleasesError: String? = null,
)

enum class SearchMediaFilter {
    ALL,
    AUDIOBOOKS,
    EBOOKS,
}

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val torBoxRepository: TorBoxRepository,
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val openLibraryRepository: OpenLibraryRepository,
    private val userSettingsDao: UserSettingsDao,
    private val tokenProvider: TokenProvider,
    private val selectedItemHolder: SelectedItemHolder,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null

    init {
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
            audibleRepository.fetchTrending(limit = 20).fold(
                onSuccess = { items ->
                    _uiState.value = _uiState.value.copy(
                        topAudiobooks = items.ifEmpty { fallbackPopularAudiobooks() },
                        topAudiobooksError = null,
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        topAudiobooks = fallbackPopularAudiobooks(),
                        topAudiobooksError = "Using sample popular titles. Audible feed failed: ${error.message ?: "request failed"}",
                    )
                },
            )
            _uiState.value = _uiState.value.copy(topAudiobooksLoading = false)
            loadNewReleases()
        }
    }

    /** Load new releases from Audible. */
    private fun loadNewReleases() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(newReleasesLoading = true)
            audibleRepository.fetchNewReleases(limit = 12).fold(
                onSuccess = { items ->
                    _uiState.value = _uiState.value.copy(
                        newReleases = items.ifEmpty { fallbackNewReleases() },
                        newReleasesError = null,
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        newReleases = fallbackNewReleases(),
                        newReleasesError = "Using sample new releases. Audible feed failed: ${error.message ?: "request failed"}",
                    )
                },
            )
            _uiState.value = _uiState.value.copy(newReleasesLoading = false)
        }
    }

    /** Load TorBox torrents into the browseable list. */
    fun loadTorBoxItems() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(torBoxLoading = true, torBoxError = null)
            val result = torBoxRepository.fetchMyLibrary()
            // We fetch the raw torrent list for display, not auto-import
            result.fold(
                onSuccess = { /* already handled via raw torrent list */ },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        torBoxError = torBoxFailureMessage(error),
                    )
                },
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
            val token = tokenProvider.getToken()
            if (token.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    torBoxLoading = false,
                    torBoxItems = emptyList(),
                    torBoxError = "Add your TorBox API key in Settings before browsing TorBox.",
                )
                return@launch
            }
            _uiState.value = _uiState.value.copy(torBoxLoading = true, torBoxError = null)
            val torrents = torBoxRepository.fetchRawTorrents()
            torrents.fold(
                onSuccess = { list ->
                    val browseableBooks = torBoxRepository.filterBrowseableBookTorrents(list)
                    _uiState.value = _uiState.value.copy(
                        torBoxItems = browseableBooks,
                        torBoxLoading = false,
                        torBoxError = if (browseableBooks.isEmpty()) {
                            "No TorBox book or audiobook torrents found."
                        } else {
                            null
                        },
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        torBoxLoading = false,
                        torBoxError = torBoxFailureMessage(error),
                    )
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
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(450)
            searchCatalogs(query)
        }
    }

    fun onSearchMediaFilterChanged(filter: SearchMediaFilter) {
        _uiState.value = _uiState.value.copy(searchMediaFilter = filter)
        val query = _uiState.value.searchQuery
        if (query.length >= 3) searchCatalogs(query)
    }

    /** Submit the current search query — triggers search on Enter. */
    fun submitSearch() {
        searchJob?.cancel()
        searchCatalogs(_uiState.value.searchQuery)
    }

    /** Search via Audible and OpenLibrary only. Scraper lookup happens on book detail pages. */
    private fun searchCatalogs(query: String) {
        if (query.length < 3) {
            _uiState.value = _uiState.value.copy(
                searchResults = emptyList(),
                searchError = null,
            )
            return
        }
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                searchLoading = true,
                searchError = null,
            )
            val results = mutableListOf<LibraryItemEntity>()
            val filter = _uiState.value.searchMediaFilter
            if (filter == SearchMediaFilter.ALL || filter == SearchMediaFilter.AUDIOBOOKS) {
                audibleRepository.search(query).fold(
                    onSuccess = { items -> results.addAll(items) },
                    onFailure = { error ->
                        if (filter == SearchMediaFilter.AUDIOBOOKS) {
                            _uiState.value = _uiState.value.copy(
                                searchResults = emptyList(),
                                searchLoading = false,
                                searchError = "Audible search failed: ${error.message ?: "search failed"}",
                            )
                            return@launch
                        }
                    },
                )
            }
            if (filter == SearchMediaFilter.ALL || filter == SearchMediaFilter.EBOOKS) {
                openLibraryRepository.search(query).fold(
                    onSuccess = { items -> results.addAll(items) },
                    onFailure = { error ->
                        if (filter == SearchMediaFilter.EBOOKS) {
                            _uiState.value = _uiState.value.copy(
                                searchResults = emptyList(),
                                searchLoading = false,
                                searchError = "Open Library search failed: ${error.message ?: "search failed"}",
                            )
                            return@launch
                        }
                    },
                )
            }

            val deduped = DiscoverResultDeduper.dedupe(results)
                .sortedWith(
                    compareBy<LibraryItemEntity> { sourceRank(it) }
                        .thenBy { it.title.lowercase() },
                )

            _uiState.value = _uiState.value.copy(
                searchResults = deduped,
                searchLoading = false,
                searchError = if (deduped.isEmpty()) "No results found." else null,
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
        _uiState.value = _uiState.value.copy(
            torBoxEnabled = enabled,
            torBoxError = if (enabled) null else null,
        )
        viewModelScope.launch {
            val existing = userSettingsDao.get() ?: UserSettingsEntity()
            userSettingsDao.upsert(existing.copy(torBoxEnabled = enabled))
        }
        if (enabled) fetchTorBoxTorrents()
    }

    private fun torBoxFailureMessage(error: Throwable): String {
        val message = error.message.orEmpty()
        return when {
            message.contains("401") || message.contains("403", ignoreCase = true) ->
                "TorBox rejected the API key. Check it in Settings."
            message.isBlank() -> "TorBox request failed. Check your connection and try again."
            else -> "TorBox request failed: $message"
        }
    }

    private fun sourceRank(item: LibraryItemEntity): Int =
        when {
            item.mediaType == MediaType.AUDIOBOOK -> 0
            else -> 1
        }

    private fun fallbackPopularAudiobooks(): List<LibraryItemEntity> = listOf(
        fallbackAudibleItem("Project Hail Mary", "Andy Weir", "B08G9PRS1K"),
        fallbackAudibleItem("The Fellowship of the Ring", "J.R.R. Tolkien", "B0099RKRTY"),
        fallbackAudibleItem("Dune", "Frank Herbert", "B002V1OF70"),
        fallbackAudibleItem("The Name of the Wind", "Patrick Rothfuss", "B002UZMLXM"),
    )

    private fun fallbackNewReleases(): List<LibraryItemEntity> = listOf(
        fallbackAudibleItem("The Mercy of Gods", "James S. A. Corey", "B0CQZ5167B"),
        fallbackAudibleItem("Wind and Truth", "Brandon Sanderson", "B0CQDHTSFJ"),
        fallbackAudibleItem("The Familiar", "Leigh Bardugo", "B0CJFPF655"),
        fallbackAudibleItem("Somewhere Beyond the Sea", "TJ Klune", "B0CMXWMTPQ"),
    )

    private fun fallbackAudibleItem(
        title: String,
        author: String,
        asin: String,
    ): LibraryItemEntity = LibraryItemEntity(
        title = title,
        author = author,
        mediaType = com.forgeandfable.domain.model.MediaType.AUDIOBOOK,
        format = com.forgeandfable.domain.model.MediaFormat.M4B,
        source = com.forgeandfable.domain.model.ContentSource.AUDIBLE,
        sourceId = asin,
        coverUrl = fallbackAudibleCoverUrl(asin),
        remoteUrl = fallbackAudibleCoverUrl(asin),
    )

    private fun fallbackAudibleCoverUrl(asin: String): String? =
        fallbackAudibleCoverUrls[asin]

    private val fallbackAudibleCoverUrls = mapOf(
        "B08G9PRS1K" to "https://m.media-amazon.com/images/I/51POf8gOyLL._SL500_.jpg",
        "B0099RKRTY" to "https://m.media-amazon.com/images/I/51eVNlqfveL._SL500_.jpg",
        "B002V1OF70" to "https://m.media-amazon.com/images/I/41rrXYM-wHL._SL500_.jpg",
        "B002UZMLXM" to "https://m.media-amazon.com/images/I/61Csiq-T2hL._SL500_.jpg",
        "B0CQZ5167B" to "https://m.media-amazon.com/images/I/51n1QX6rs9L._SL500_.jpg",
        "B0CQDHTSFJ" to "https://m.media-amazon.com/images/I/41-RjGC9YyL._SL500_.jpg",
        "B0CJFPF655" to "https://m.media-amazon.com/images/I/41qnm-2NsGL._SL500_.jpg",
        "B0CMXWMTPQ" to "https://m.media-amazon.com/images/I/5109rtm8orL._SL500_.jpg",
    )
}
