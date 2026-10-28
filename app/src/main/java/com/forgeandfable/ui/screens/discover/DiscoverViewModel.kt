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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.forgeandfable.domain.search.isCurrentSearch
import com.forgeandfable.domain.search.rethrowIfCancelled
import javax.inject.Inject

data class DiscoverUiState(
    val searchQuery: String = "",
    val searchMediaFilter: SearchMediaFilter = SearchMediaFilter.AUDIOBOOKS,
    val searchResults: List<LibraryItemEntity> = emptyList(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val searchProviders: List<CatalogProviderStatus> = emptyList(),
    val addedItemId: String? = null,       // flash feedback
    val selectedItemId: Long? = null,      // for navigation to detail
    val recentlyViewed: List<LibraryItemEntity> = emptyList(),
    val audiobookPopular: List<LibraryItemEntity> = emptyList(),
    val ebookPopular: List<LibraryItemEntity> = emptyList(),
    val popularLoading: Boolean = false,
    val popularError: String? = null,
    /**
     * The Popular feed for that media type failed, so its rows are bundled
     * samples. Drives the offline banner and the "Offline suggestions" title.
     */
    val audiobookCatalogueOffline: Boolean = false,
    val ebookCatalogueOffline: Boolean = false,
    val audiobookNewReleases: List<LibraryItemEntity> = emptyList(),
    val ebookNewReleases: List<LibraryItemEntity> = emptyList(),
    val newReleasesLoading: Boolean = false,
    val newReleasesError: String? = null,
    val audiobookHighlyRated: List<LibraryItemEntity> = emptyList(),
    val ebookHighlyRated: List<LibraryItemEntity> = emptyList(),
    val highlyRatedLoading: Boolean = false,
    val highlyRatedError: String? = null,
    val personalization: DiscoverPersonalizationPlan = DiscoverPersonalizationPlan(),
    val recommended: List<LibraryItemEntity> = emptyList(),
    val recommendedLoading: Boolean = false,
    val moreLikeThis: List<LibraryItemEntity> = emptyList(),
    val moreLikeLoading: Boolean = false,
    val continueSeries: List<LibraryItemEntity> = emptyList(),
    val continueSeriesLoading: Boolean = false,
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
    private val recoveringFeeds = mutableSetOf<SearchMediaFilter>()
    private var searchGeneration = 0L

    init {
        // Load popular first so Discover has useful content before secondary rows.
        loadGenres()
        loadAudiobookFeeds()
        loadEbookFeeds()
        loadHighlyRatedFeeds()
        loadPersonalization()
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

    /** Load popular + new audiobooks from Audible. */
    private fun loadAudiobookFeeds(onPopularLoaded: () -> Unit = {}) {
        viewModelScope.launch {
            val showLoading = _uiState.value.searchMediaFilter == SearchMediaFilter.AUDIOBOOKS
            if (showLoading) {
                _uiState.value = _uiState.value.copy(popularLoading = true)
            }
            audibleRepository.fetchTrending(limit = 20).fold(
                onSuccess = { items ->
                    _uiState.value = _uiState.value.copy(
                        audiobookPopular = items.ifEmpty { fallbackPopularAudiobooks() },
                        popularError = if (showLoading) null else _uiState.value.popularError,
                        audiobookCatalogueOffline = false,
                    )
                },
                onFailure = {
                    // The banner explains the failure; the row is retitled.
                    _uiState.value = _uiState.value.copy(
                        audiobookPopular = fallbackPopularAudiobooks(),
                        audiobookCatalogueOffline = true,
                    )
                },
            )
            onPopularLoaded()
            if (showLoading) {
                _uiState.value = _uiState.value.copy(popularLoading = false)
            }
            loadAudiobookNewReleases()
        }
    }

    private fun loadAudiobookNewReleases() {
        viewModelScope.launch {
            val showLoading = _uiState.value.searchMediaFilter == SearchMediaFilter.AUDIOBOOKS
            if (showLoading) {
                _uiState.value = _uiState.value.copy(newReleasesLoading = true)
            }
            audibleRepository.fetchNewReleases(limit = 12).fold(
                onSuccess = { items ->
                    _uiState.value = _uiState.value.copy(
                        audiobookNewReleases = items.ifEmpty { fallbackNewAudiobooks() },
                        newReleasesError = if (showLoading) null else _uiState.value.newReleasesError,
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(
                        audiobookNewReleases = fallbackNewAudiobooks(),
                        newReleasesError = if (showLoading) {
                            "Offline samples, not this week's releases."
                        } else {
                            _uiState.value.newReleasesError
                        },
                    )
                },
            )
            if (showLoading) {
                _uiState.value = _uiState.value.copy(newReleasesLoading = false)
            }
        }
    }

    /** Load popular + new ebooks from Open Library. */
    private fun loadEbookFeeds(onPopularLoaded: () -> Unit = {}) {
        viewModelScope.launch {
            val showLoading = _uiState.value.searchMediaFilter == SearchMediaFilter.EBOOKS
            if (showLoading) {
                _uiState.value = _uiState.value.copy(popularLoading = true)
            }
            openLibraryRepository.fetchTrending(limit = 20).fold(
                onSuccess = { items ->
                    _uiState.value = _uiState.value.copy(
                        ebookPopular = items.ifEmpty { fallbackPopularEbooks() },
                        popularError = if (showLoading) null else _uiState.value.popularError,
                        ebookCatalogueOffline = false,
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(
                        ebookPopular = fallbackPopularEbooks(),
                        ebookCatalogueOffline = true,
                    )
                },
            )
            onPopularLoaded()
            if (showLoading) {
                _uiState.value = _uiState.value.copy(popularLoading = false)
            }
            loadEbookNewReleases()
        }
    }

    private fun loadEbookNewReleases() {
        viewModelScope.launch {
            val showLoading = _uiState.value.searchMediaFilter == SearchMediaFilter.EBOOKS
            if (showLoading) {
                _uiState.value = _uiState.value.copy(newReleasesLoading = true)
            }
            openLibraryRepository.fetchNew(limit = 12).fold(
                onSuccess = { items ->
                    _uiState.value = _uiState.value.copy(
                        ebookNewReleases = items.ifEmpty { fallbackNewEbooks() },
                        newReleasesError = if (showLoading) null else _uiState.value.newReleasesError,
                    )
                },
                onFailure = {
                    _uiState.value = _uiState.value.copy(
                        ebookNewReleases = fallbackNewEbooks(),
                        newReleasesError = if (showLoading) {
                            "Offline samples, not this week's releases."
                        } else {
                            _uiState.value.newReleasesError
                        },
                    )
                },
            )
            if (showLoading) {
                _uiState.value = _uiState.value.copy(newReleasesLoading = false)
            }
        }
    }

    /** Update the search query without triggering a search. */
    fun onSearchQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
        if (query.length < 3) {
            invalidateCatalogSearch()
            _uiState.value = _uiState.value.copy(
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
                searchProviders = emptyList(),
            )
            return
        }
        startCatalogSearch(query, debounce = true)
    }

    fun onSearchMediaFilterChanged(filter: SearchMediaFilter) {
        val previous = _uiState.value.searchMediaFilter
        _uiState.value = _uiState.value.copy(
            searchMediaFilter = filter,
            popularError = null,
            newReleasesError = null,
            highlyRatedError = null,
        )
        val query = _uiState.value.searchQuery
        if (query.length >= 3) {
            startCatalogSearch(query)
        } else {
            invalidateCatalogSearch()
        }
        // If browsing a genre, re-trigger browse with the new filter
        _uiState.value.selectedGenre?.let { genre ->
            browseGenre(genre, reset = true)
        }
        if (previous != filter) {
            ensureFeedsLoaded(filter)
            loadPersonalization()
        }
    }

    private fun ensureFeedsLoaded(filter: SearchMediaFilter) {
        when (filter) {
            SearchMediaFilter.AUDIOBOOKS -> {
                if (_uiState.value.audiobookPopular.isEmpty()) loadAudiobookFeeds()
                else if (_uiState.value.audiobookNewReleases.isEmpty()) loadAudiobookNewReleases()
                if (_uiState.value.audiobookHighlyRated.isEmpty()) loadHighlyRatedFeeds()
            }
            SearchMediaFilter.EBOOKS -> {
                if (_uiState.value.ebookPopular.isEmpty()) loadEbookFeeds()
                else if (_uiState.value.ebookNewReleases.isEmpty()) loadEbookNewReleases()
                if (_uiState.value.ebookHighlyRated.isEmpty()) loadHighlyRatedFeeds()
            }
        }
    }

    private fun loadHighlyRatedFeeds() {
        viewModelScope.launch {
            val filter = _uiState.value.searchMediaFilter
            _uiState.value = _uiState.value.copy(highlyRatedLoading = true)
            when (filter) {
                SearchMediaFilter.AUDIOBOOKS -> {
                    audibleRepository.fetchHighlyRated(limit = 12).fold(
                        onSuccess = { items ->
                            _uiState.value = _uiState.value.copy(
                                audiobookHighlyRated = items.ifEmpty { fallbackPopularAudiobooks() },
                                highlyRatedError = null,
                            )
                        },
                        onFailure = {
                            _uiState.value = _uiState.value.copy(
                                audiobookHighlyRated = fallbackPopularAudiobooks(),
                                highlyRatedError = "Offline samples, not live ratings.",
                            )
                        },
                    )
                }
                SearchMediaFilter.EBOOKS -> {
                    openLibraryRepository.fetchHighlyRated(limit = 12).fold(
                        onSuccess = { items ->
                            _uiState.value = _uiState.value.copy(
                                ebookHighlyRated = items.ifEmpty { fallbackPopularEbooks() },
                                highlyRatedError = null,
                            )
                        },
                        onFailure = {
                            _uiState.value = _uiState.value.copy(
                                ebookHighlyRated = fallbackPopularEbooks(),
                                highlyRatedError = "Offline samples, not live ratings.",
                            )
                        },
                    )
                }
            }
            // Also warm the inactive cache so pill switches stay snappy.
            if (filter == SearchMediaFilter.AUDIOBOOKS && _uiState.value.ebookHighlyRated.isEmpty()) {
                openLibraryRepository.fetchHighlyRated(limit = 12).onSuccess { items ->
                    _uiState.value = _uiState.value.copy(
                        ebookHighlyRated = items.ifEmpty { fallbackPopularEbooks() },
                    )
                }
            }
            if (filter == SearchMediaFilter.EBOOKS && _uiState.value.audiobookHighlyRated.isEmpty()) {
                audibleRepository.fetchHighlyRated(limit = 12).onSuccess { items ->
                    _uiState.value = _uiState.value.copy(
                        audiobookHighlyRated = items.ifEmpty { fallbackPopularAudiobooks() },
                    )
                }
            }
            _uiState.value = _uiState.value.copy(highlyRatedLoading = false)
        }
    }

    private fun loadPersonalization() {
        viewModelScope.launch {
            val libraryItems = runCatching { libraryRepository.getAllItems() }.getOrElse { emptyList() }
            val profile = buildDiscoverTasteProfile(
                libraryItems = libraryItems,
                recentlyViewed = _uiState.value.recentlyViewed,
            )
            val plan = resolveDiscoverPersonalization(profile)
            _uiState.value = _uiState.value.copy(personalization = plan)

            if (!plan.hasPersonalization) {
                _uiState.value = _uiState.value.copy(
                    recommended = emptyList(),
                    moreLikeThis = emptyList(),
                    continueSeries = emptyList(),
                    recommendedLoading = false,
                    moreLikeLoading = false,
                    continueSeriesLoading = false,
                )
                return@launch
            }

            val filter = _uiState.value.searchMediaFilter
            plan.recommendedGenre?.let { genre ->
                _uiState.value = _uiState.value.copy(recommendedLoading = true)
                val recommended = when (filter) {
                    SearchMediaFilter.AUDIOBOOKS ->
                        audibleRepository.fetchTrending(limit = 12, genre = genre).getOrElse { emptyList() }
                    SearchMediaFilter.EBOOKS ->
                        openLibraryRepository.fetchTrending(limit = 12, subject = genre).getOrElse { emptyList() }
                }
                _uiState.value = _uiState.value.copy(
                    recommended = excludeLibraryOwned(recommended, libraryItems).take(12),
                    recommendedLoading = false,
                )
            }

            plan.moreLikeAuthor?.let { author ->
                _uiState.value = _uiState.value.copy(moreLikeLoading = true)
                val more = when (filter) {
                    SearchMediaFilter.AUDIOBOOKS ->
                        audibleRepository.search(query = author, author = author).getOrElse { emptyList() }
                    SearchMediaFilter.EBOOKS ->
                        openLibraryRepository.search(query = author, author = author).getOrElse { emptyList() }
                }
                _uiState.value = _uiState.value.copy(
                    moreLikeThis = excludeLibraryOwned(more, libraryItems).take(12),
                    moreLikeLoading = false,
                )
            }

            plan.continueSeriesName?.let { series ->
                _uiState.value = _uiState.value.copy(continueSeriesLoading = true)
                val seriesHits = when (filter) {
                    SearchMediaFilter.AUDIOBOOKS ->
                        audibleRepository.search(query = series).getOrElse { emptyList() }
                    SearchMediaFilter.EBOOKS ->
                        openLibraryRepository.search(query = series).getOrElse { emptyList() }
                }
                _uiState.value = _uiState.value.copy(
                    continueSeries = excludeLibraryOwned(seriesHits, libraryItems).take(12),
                    continueSeriesLoading = false,
                )
            }
        }
    }

    /** Submit the current search query — triggers search on Enter. */
    fun submitSearch() {
        startCatalogSearch(_uiState.value.searchQuery)
    }

    private fun invalidateCatalogSearch() {
        searchJob?.cancel()
        searchGeneration++
        searchJob = null
    }

    private fun startCatalogSearch(query: String, debounce: Boolean = false) {
        invalidateCatalogSearch()
        val generation = searchGeneration
        searchJob = viewModelScope.launch {
            if (debounce) delay(450)
            searchCatalogs(query, generation)
        }
    }

    /** Search via Audible and OpenLibrary only. Scraper lookup happens on book detail pages. */
    private suspend fun searchCatalogs(query: String, generation: Long) {
        if (!isCurrentSearch(generation, searchGeneration)) return
        if (query.length < 3) {
            _uiState.value = _uiState.value.copy(
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
                searchProviders = emptyList(),
            )
            return
        }
        val filter = _uiState.value.searchMediaFilter
        val providers = when (filter) {
            SearchMediaFilter.AUDIOBOOKS ->
                CatalogSearchProgress.start(listOf(CatalogSearchProgress.AUDIBLE))
            SearchMediaFilter.EBOOKS -> CatalogSearchProgress.start(
                listOf(CatalogSearchProgress.GOOGLE_BOOKS, CatalogSearchProgress.OPEN_LIBRARY),
            )
        }
        _uiState.value = _uiState.value.copy(
            searchLoading = true,
            searchError = null,
            searchProviders = providers,
            searchResults = emptyList(),
        )
        coroutineScope {
            if (filter == SearchMediaFilter.AUDIOBOOKS) {
                launch {
                    val result = audibleRepository.search(query)
                    result.rethrowIfCancelled()
                    result.fold(
                        onSuccess = { items ->
                            publishCatalogResult(
                                query = query,
                                filter = filter,
                                name = CatalogSearchProgress.AUDIBLE,
                                items = items,
                                generation = generation,
                            )
                        },
                        onFailure = { error ->
                            publishCatalogFailure(
                                query = query,
                                filter = filter,
                                name = CatalogSearchProgress.AUDIBLE,
                                error = error.message ?: "search failed",
                                generation = generation,
                            )
                        },
                    )
                }
            }
            if (filter == SearchMediaFilter.EBOOKS) {
                launch {
                    val result = googleBooksRepository.search(query)
                    result.rethrowIfCancelled()
                    result.fold(
                        onSuccess = { items ->
                            publishCatalogResult(
                                query = query,
                                filter = filter,
                                name = CatalogSearchProgress.GOOGLE_BOOKS,
                                items = items,
                                generation = generation,
                            )
                        },
                        onFailure = { error ->
                            publishCatalogFailure(
                                query = query,
                                filter = filter,
                                name = CatalogSearchProgress.GOOGLE_BOOKS,
                                error = error.message ?: "search failed",
                                generation = generation,
                            )
                        },
                    )
                }
                launch {
                    val result = openLibraryRepository.search(query)
                    result.rethrowIfCancelled()
                    result.fold(
                        onSuccess = { items ->
                            publishCatalogResult(
                                query = query,
                                filter = filter,
                                name = CatalogSearchProgress.OPEN_LIBRARY,
                                items = items,
                                generation = generation,
                            )
                        },
                        onFailure = { error ->
                            publishCatalogFailure(
                                query = query,
                                filter = filter,
                                name = CatalogSearchProgress.OPEN_LIBRARY,
                                error = error.message ?: "search failed",
                                generation = generation,
                            )
                        },
                    )
                }
            }
        }
    }

    private fun publishCatalogResult(
        query: String,
        filter: SearchMediaFilter,
        name: String,
        items: List<LibraryItemEntity>,
        generation: Long,
    ) {
        publishCatalog(query, filter, generation) { providers ->
            CatalogSearchProgress.succeed(providers, name, items)
        }
        val state = _uiState.value
        CatalogSearchProgress.feedsToRecover(
            filter = filter,
            audiobookCatalogueOffline = state.audiobookCatalogueOffline,
            ebookCatalogueOffline = state.ebookCatalogueOffline,
        )?.let(::recoverOfflineFeeds)
    }

    /**
     * The catalogue answered a search, so refetch the rows that fell back to
     * samples. Their loaders clear the offline flag, and with it the banner
     * and the "Offline suggestions" title, once the real feed arrives.
     */
    private fun recoverOfflineFeeds(filter: SearchMediaFilter) {
        if (!recoveringFeeds.add(filter)) return
        when (filter) {
            SearchMediaFilter.AUDIOBOOKS -> loadAudiobookFeeds { recoveringFeeds.remove(filter) }
            SearchMediaFilter.EBOOKS -> loadEbookFeeds { recoveringFeeds.remove(filter) }
        }
        if (_uiState.value.searchMediaFilter == filter) loadHighlyRatedFeeds()
    }

    private fun publishCatalogFailure(
        query: String,
        filter: SearchMediaFilter,
        name: String,
        error: String,
        generation: Long,
    ) {
        publishCatalog(query, filter, generation) { providers ->
            CatalogSearchProgress.fail(providers, name, error)
        }
    }

    private fun publishCatalog(
        query: String,
        filter: SearchMediaFilter,
        generation: Long,
        updateProviders: (List<CatalogProviderStatus>) -> List<CatalogProviderStatus>,
    ) {
        if (!isCurrentSearch(generation, searchGeneration)) return
        _uiState.update { state ->
            val providers = updateProviders(state.searchProviders)
            state.copy(
                searchProviders = providers,
                searchResults = CatalogSearchProgress.visibleResults(query, filter, providers),
                searchLoading = CatalogSearchProgress.isSearching(providers),
                searchError = CatalogSearchProgress.errorMessage(filter, providers),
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
            loadAudiobookFeeds()
            loadEbookFeeds()
            loadHighlyRatedFeeds()
            loadPersonalization()
            searchJob?.cancel()
            if (_uiState.value.searchQuery.length >= 3) {
                startCatalogSearch(_uiState.value.searchQuery)
            } else {
                invalidateCatalogSearch()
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

    private fun fallbackNewAudiobooks(): List<LibraryItemEntity> = listOf(
        fallbackAudibleItem("The Mercy of Gods", "James S. A. Corey", "B0CQZ5167B"),
        fallbackAudibleItem("Wind and Truth", "Brandon Sanderson", "B0CQDHTSFJ"),
        fallbackAudibleItem("The Familiar", "Leigh Bardugo", "B0CJFPF655"),
        fallbackAudibleItem("Somewhere Beyond the Sea", "TJ Klune", "B0CMXWMTPQ"),
    )

    private fun fallbackPopularEbooks(): List<LibraryItemEntity> = listOf(
        fallbackEbookItem("Pride and Prejudice", "Jane Austen", "OL1168007W"),
        fallbackEbookItem("Frankenstein", "Mary Shelley", "OL450061W"),
        fallbackEbookItem("The Great Gatsby", "F. Scott Fitzgerald", "OL468431W"),
        fallbackEbookItem("1984", "George Orwell", "OL1168083W"),
    )

    private fun fallbackNewEbooks(): List<LibraryItemEntity> = listOf(
        fallbackEbookItem("Tomorrow, and Tomorrow, and Tomorrow", "Gabrielle Zevin", "OL27908438W"),
        fallbackEbookItem("Fourth Wing", "Rebecca Yarros", "OL28740676W"),
        fallbackEbookItem("Lessons in Chemistry", "Bonnie Garmus", "OL27331894W"),
        fallbackEbookItem("The Midnight Library", "Matt Haig", "OL20893710W"),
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

    private fun fallbackEbookItem(
        title: String,
        author: String,
        workId: String,
    ): LibraryItemEntity = LibraryItemEntity(
        title = title,
        author = author,
        mediaType = com.forgeandfable.domain.model.MediaType.EBOOK,
        format = com.forgeandfable.domain.model.MediaFormat.EPUB,
        source = com.forgeandfable.domain.model.ContentSource.OPEN_LIBRARY,
        sourceId = workId,
        remoteUrl = "https://openlibrary.org/works/$workId",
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
