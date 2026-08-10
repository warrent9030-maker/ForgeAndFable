package com.forgeandfable.ui.screens.discover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.GenreItem
import com.forgeandfable.data.repository.GenreRepository
import com.forgeandfable.data.repository.GoogleBooksRepository
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.OpenLibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DiscoverUiState(
    val searchQuery: String = "",
    val searchMediaFilter: SearchMediaFilter = SearchMediaFilter.AUDIOBOOKS,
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
    val isRefreshing: Boolean = false,
    val genres: List<GenreItem> = emptyList(),
    val genresLoading: Boolean = false,
    val genresError: String? = null,
    val selectedGenre: GenreItem? = null,
    val genreResults: List<LibraryItemEntity> = emptyList(),
    val genreResultsLoading: Boolean = false,
    val genreResultsError: String? = null,
    val genreResultsPage: Int = 0,
    val genreResultsHasMore: Boolean = false,
)

enum class SearchMediaFilter {
    AUDIOBOOKS,
    EBOOKS,
}

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val openLibraryRepository: OpenLibraryRepository,
    private val googleBooksRepository: GoogleBooksRepository,
    private val genreRepository: GenreRepository,
    private val selectedItemHolder: SelectedItemHolder,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null

    init {
        // Load popular first so Discover has useful content before secondary rows.
        loadGenres()
        loadTopAudiobooks()
        // The two Audible shelves are independent; don't make new releases wait
        // for the popular shelf's network round trip.
        loadNewReleases()
    }

    fun loadGenres() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(genresLoading = true)
            genreRepository.fetchAllGenres().fold(
                onSuccess = { genres ->
                    _uiState.value = _uiState.value.copy(
                        genres = genres.ifEmpty { GenreRepository.fallbackGenres },
                        genresError = null,
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        genres = GenreRepository.fallbackGenres,
                        genresError = "Using starter genres. Genre feed failed: ${error.message ?: "request failed"}",
                    )
                },
            )
            _uiState.value = _uiState.value.copy(genresLoading = false)
        }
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

    /** Update the search query without triggering a search. */
    fun onSearchQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        searchJob?.cancel()
        searchJob = if (query.length < 3) {
            _uiState.value = _uiState.value.copy(
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
            )
            null
        } else {
            viewModelScope.launch {
                delay(450)
                searchCatalogs(query)
            }
        }
    }

    fun onSearchMediaFilterChanged(filter: SearchMediaFilter) {
        _uiState.value = _uiState.value.copy(searchMediaFilter = filter)
        val query = _uiState.value.searchQuery
        searchJob?.cancel()
        if (query.length >= 3) {
            searchJob = viewModelScope.launch { searchCatalogs(query) }
        }
        // If browsing a genre, re-trigger browse with the new filter
        _uiState.value.selectedGenre?.let { genre ->
            browseGenre(genre, reset = true)
        }
    }

    /** Submit the current search query — triggers search on Enter. */
    fun submitSearch() {
        searchJob?.cancel()
        searchJob = viewModelScope.launch { searchCatalogs(_uiState.value.searchQuery) }
    }

    /** Search via Audible and OpenLibrary only. Scraper lookup happens on book detail pages. */
    private suspend fun searchCatalogs(query: String) {
        if (query.length < 3) {
            _uiState.value = _uiState.value.copy(
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
            )
            return
        }
        _uiState.value = _uiState.value.copy(
            searchLoading = true,
            searchError = null,
        )
        val results = mutableListOf<LibraryItemEntity>()
        val filter = _uiState.value.searchMediaFilter
        if (filter == SearchMediaFilter.AUDIOBOOKS) {
            audibleRepository.search(query).fold(
                onSuccess = { items -> results.addAll(items) },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        searchResults = emptyList(),
                        searchLoading = false,
                        searchError = "Audible search failed: ${error.message ?: "search failed"}",
                    )
                    return
                },
            )
        }
        if (filter == SearchMediaFilter.EBOOKS) {
            // These are independent catalogues. Run them together so ebook
            // search latency is the slower request, not the sum of both.
            val (googleBooksResult, openLibraryResult) = coroutineScope {
                val googleBooks = async { googleBooksRepository.search(query) }
                val openLibrary = async { openLibraryRepository.search(query) }
                googleBooks.await() to openLibrary.await()
            }
            var googleBooksFailed = false
            var openLibraryFailed = false
            val googleBooksItems = googleBooksResult.fold(
                onSuccess = { items -> items },
                onFailure = {
                    googleBooksFailed = true
                    emptyList()
                },
            )
            val openLibraryItems = openLibraryResult.fold(
                onSuccess = { items -> items },
                onFailure = {
                    openLibraryFailed = true
                    emptyList()
                },
            )
            results.addAll(
                DiscoverEbookResultMerger.merge(
                    googleBooks = googleBooksItems,
                    openLibrary = openLibraryItems,
                ),
            )
            if (results.isEmpty() && googleBooksFailed && openLibraryFailed) {
                _uiState.value = _uiState.value.copy(
                    searchResults = emptyList(),
                    searchLoading = false,
                    searchError = "Ebook search failed.",
                )
                return
            }
        }

        val deduped = DiscoverSearchRanker.rank(
            query = query,
            items = DiscoverResultDeduper.dedupe(results),
        )

        _uiState.value = _uiState.value.copy(
            searchResults = deduped,
            searchLoading = false,
            searchError = if (deduped.isEmpty()) "No results found." else null,
        )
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
        selectedItemHolder.searchMediaFilter = when (item.mediaType) {
            com.forgeandfable.domain.model.MediaType.AUDIOBOOK -> SearchMediaFilter.AUDIOBOOKS.name
            com.forgeandfable.domain.model.MediaType.EBOOK -> SearchMediaFilter.EBOOKS.name
        }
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

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true)
            loadGenres()
            loadTopAudiobooks()
            loadNewReleases()
            searchJob?.cancel()
            if (_uiState.value.searchQuery.length >= 3) {
                searchCatalogs(_uiState.value.searchQuery)
            }
            _uiState.value.selectedGenre?.let { genre ->
                browseGenre(genre, reset = true)
            }
            delay(400)
            _uiState.value = _uiState.value.copy(isRefreshing = false)
        }
    }

    fun onGenreSelected(genre: GenreItem) {
        browseGenre(genre, reset = true)
    }

    fun loadMoreGenreResults() {
        val genre = _uiState.value.selectedGenre ?: return
        if (_uiState.value.genreResultsLoading || !_uiState.value.genreResultsHasMore) return
        browseGenre(genre, reset = false)
    }

    fun clearGenreSelection() {
        _uiState.value = _uiState.value.copy(
            selectedGenre = null,
            genreResults = emptyList(),
            genreResultsLoading = false,
            genreResultsError = null,
            genreResultsPage = 0,
            genreResultsHasMore = false,
        )
    }

    private fun browseGenre(genre: GenreItem, reset: Boolean) {
        viewModelScope.launch {
            val nextPage = if (reset) 0 else _uiState.value.genreResultsPage + 1
            val activeFilter = _uiState.value.searchMediaFilter
            _uiState.value = _uiState.value.copy(
                selectedGenre = genre,
                genreResultsLoading = true,
                genreResultsError = null,
                genreResults = if (reset) emptyList() else _uiState.value.genreResults,
                genreResultsPage = if (reset) 0 else _uiState.value.genreResultsPage,
            )

            val mediaType = when (activeFilter) {
                SearchMediaFilter.AUDIOBOOKS -> com.forgeandfable.domain.model.MediaType.AUDIOBOOK
                SearchMediaFilter.EBOOKS -> com.forgeandfable.domain.model.MediaType.EBOOK
            }

            genreRepository.browseGenre(
                genre = genre.subject,
                limit = GENRE_PAGE_SIZE,
                offset = nextPage * GENRE_PAGE_SIZE,
                mediaType = mediaType,
            ).fold(
                onSuccess = { items ->
                    val merged = if (reset) items else _uiState.value.genreResults + items
                    val deduped = DiscoverResultDeduper.dedupe(merged)
                    _uiState.value = _uiState.value.copy(
                        genreResults = deduped,
                        genreResultsLoading = false,
                        genreResultsError = if (deduped.isEmpty()) {
                            "No results found for '${genre.label}'."
                        } else {
                            null
                        },
                        genreResultsPage = nextPage,
                        genreResultsHasMore = items.size >= GENRE_PAGE_SIZE,
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        genreResultsLoading = false,
                        genreResultsError = "Genre browse failed: ${error.message ?: "request failed"}",
                        genreResultsHasMore = false,
                    )
                },
            )
        }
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

    private companion object {
        const val GENRE_PAGE_SIZE = 20
    }
}
