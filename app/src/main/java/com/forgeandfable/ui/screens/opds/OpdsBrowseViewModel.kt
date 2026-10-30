package com.forgeandfable.ui.screens.opds

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.opds.OpdsAcquisition
import com.forgeandfable.data.opds.OpdsCatalogue
import com.forgeandfable.data.opds.OpdsCatalogueStore
import com.forgeandfable.data.opds.OpdsClient
import com.forgeandfable.data.opds.OpdsDownloadState
import com.forgeandfable.data.opds.OpdsDownloads
import com.forgeandfable.data.opds.OpdsEntry
import com.forgeandfable.data.opds.OpdsException
import com.forgeandfable.data.opds.OpdsSearch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OpdsBrowseUiState(
    val title: String = "",
    val entries: List<OpdsEntry> = emptyList(),
    val nextUrl: String? = null,
    val search: OpdsSearch? = null,
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val isSearching: Boolean = false,
    val error: String? = null,
    val moreError: String? = null,
    val searchError: String? = null,
    /** The book whose page is open over the list. */
    val selected: OpdsEntry? = null,
)

/** One page of a catalogue: its entries, further pages, search, and a book's downloads. */
@HiltViewModel
class OpdsBrowseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val store: OpdsCatalogueStore,
    private val client: OpdsClient,
    private val downloads: OpdsDownloads,
) : ViewModel() {
    private val catalogueId: String = savedStateHandle["catalogueId"] ?: ""
    private val pageUrl: String? = savedStateHandle["url"]
    private var catalogue: OpdsCatalogue? = null

    private val _uiState = MutableStateFlow(OpdsBrowseUiState())
    val uiState: StateFlow<OpdsBrowseUiState> = _uiState.asStateFlow()

    private val _openFeed = Channel<String>(Channel.BUFFERED)

    /** Feed URLs to open as a new page; search results arrive here. */
    val openFeed: Flow<String> = _openFeed.receiveAsFlow()

    init {
        load()
    }

    fun load() {
        _uiState.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            val current = catalogue ?: store.get(catalogueId)
            if (current == null) {
                _uiState.update { it.copy(isLoading = false, error = "This catalogue has been removed.") }
                return@launch
            }
            catalogue = current
            _uiState.update { it.copy(title = it.title.ifEmpty { current.title }) }
            runCatching { client.fetchFeed(current, pageUrl ?: current.url) }.fold(
                onSuccess = { feed ->
                    _uiState.update {
                        it.copy(
                            title = feed.title,
                            entries = feed.entries,
                            nextUrl = feed.nextUrl?.takeIf { next -> next != (pageUrl ?: current.url) },
                            search = feed.search,
                            isLoading = false,
                        )
                    }
                },
                onFailure = { error -> _uiState.update { it.copy(isLoading = false, error = error.userMessage()) } },
            )
        }
    }

    fun loadMore() {
        val state = _uiState.value
        val next = state.nextUrl ?: return
        val current = catalogue ?: return
        if (state.isLoadingMore) return
        _uiState.update { it.copy(isLoadingMore = true, moreError = null) }
        viewModelScope.launch {
            runCatching { client.fetchFeed(current, next) }.fold(
                onSuccess = { feed ->
                    _uiState.update {
                        it.copy(
                            entries = it.entries + feed.entries,
                            // A server that links a page to itself would otherwise loop forever.
                            nextUrl = feed.nextUrl?.takeIf { following -> following != next },
                            isLoadingMore = false,
                        )
                    }
                },
                onFailure = { error -> _uiState.update { it.copy(isLoadingMore = false, moreError = error.userMessage()) } },
            )
        }
    }

    fun search(query: String) {
        val search = _uiState.value.search ?: return
        val current = catalogue ?: return
        if (query.isBlank() || _uiState.value.isSearching) return
        _uiState.update { it.copy(isSearching = true, searchError = null) }
        viewModelScope.launch {
            runCatching { client.searchUrl(current, search, query) }.fold(
                onSuccess = { url ->
                    _uiState.update { it.copy(isSearching = false) }
                    _openFeed.send(url)
                },
                onFailure = { error -> _uiState.update { it.copy(isSearching = false, searchError = error.userMessage()) } },
            )
        }
    }

    fun clearSearchError() = _uiState.update { it.copy(searchError = null) }

    fun openBook(entry: OpdsEntry) = _uiState.update { it.copy(selected = entry) }

    fun closeBook() = _uiState.update { it.copy(selected = null) }

    fun downloadState(acquisition: OpdsAcquisition): Flow<OpdsDownloadState> =
        catalogue?.let { downloads.observe(it, acquisition) } ?: flowOf(OpdsDownloadState.Idle)

    /** Whether one of the book's downloads is in the library, for its card in the list. */
    fun inLibrary(entry: OpdsEntry): Flow<Boolean> {
        if (entry.acquisitions.isEmpty()) return flowOf(false)
        return combine(entry.acquisitions.map(::downloadState)) { states -> states.any { it is OpdsDownloadState.Done } }
    }

    fun download(entry: OpdsEntry, acquisition: OpdsAcquisition) {
        val current = catalogue ?: return
        viewModelScope.launch { downloads.start(current, entry, acquisition) }
    }

    /** The sign-in header for a cover on the catalogue's own server, so private covers load. */
    fun coverAuthorization(url: String): String? = catalogue?.let { client.authorizationFor(it, url) }

    private fun Throwable.userMessage(): String =
        (this as? OpdsException)?.message ?: "Couldn't load this page. Try again."
}
