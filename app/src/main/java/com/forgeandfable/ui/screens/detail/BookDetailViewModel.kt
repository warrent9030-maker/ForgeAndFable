package com.forgeandfable.ui.screens.detail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.download.AppStorageDownloader
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.ScraperConfigRepository
import com.forgeandfable.domain.model.SelectedItemHolder
import com.forgeandfable.domain.scraper.ScraperEngine
import com.forgeandfable.data.remote.auth.TokenProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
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
    val sourceAddingId: String? = null,
    val sourceActionMessage: String? = null,
    val sourceActionError: String? = null,
)

@HiltViewModel
class BookDetailViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val scraperConfigRepository: ScraperConfigRepository,
    private val scraperEngine: ScraperEngine,
    private val torBoxRepository: TorBoxRepository,
    private val audibleRepository: AudibleRepository,
    private val tokenProvider: TokenProvider,
    private val appStorageDownloader: AppStorageDownloader,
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

        viewModelScope.launch(Dispatchers.IO) {
            enrichCoverArt(sourceResults)
        }
    }

    private suspend fun enrichCoverArt(sourceResults: List<SourceResult>) {
        val missingCoverItems = sourceResults.flatMap { sourceResult ->
            sourceResult.items
                .filter { it.coverUrl.isNullOrBlank() }
                .map { sourceResult.scraperName to it }
        }

        coroutineScope {
            missingCoverItems.map { (scraperName, sourceItem) ->
                async {
                    val coverUrl = audibleRepository
                        .search(sourceItem.title, sourceItem.author, "us")
                        .getOrNull()
                        ?.firstOrNull()
                        ?.coverUrl
                        ?.takeIf { it.isNotBlank() }

                    if (coverUrl != null) {
                        _uiState.update { state ->
                            state.copy(
                                sources = state.sources.map { sourceResult ->
                                    if (sourceResult.scraperName != scraperName) {
                                        sourceResult
                                    } else {
                                        sourceResult.copy(
                                            items = sourceResult.items.map { item ->
                                                if (item.matchesSourceItem(sourceItem) && item.coverUrl.isNullOrBlank()) {
                                                    item.copy(coverUrl = coverUrl)
                                                } else {
                                                    item
                                                }
                                            },
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
            }.awaitAll()
        }
    }

    fun addSource(target: LibraryItemEntity) {
        viewModelScope.launch {
            val remote = target.remoteUrl
            if (remote.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    sourceActionError = "This source has no downloadable URL.",
                    sourceActionMessage = null,
                )
                return@launch
            }

            _uiState.value = _uiState.value.copy(
                sourceAddingId = target.sourceId,
                sourceActionError = null,
                sourceActionMessage = null,
            )

            if (remote.startsWith("magnet:", ignoreCase = true)) {
                // 1. Queue on TorBox
                val torrentResult = torBoxRepository.createTorrent(remote)
                val torrentId = torrentResult.getOrNull()

                if (torrentResult.isFailure || torrentId == null || torrentId == 0) {
                    val error = torrentResult.exceptionOrNull()
                    _uiState.value = _uiState.value.copy(
                        sourceAddingId = null,
                        sourceActionError = error?.message ?: "Failed to queue torrent on TorBox",
                    )
                    return@launch
                }

                // 2. Save to library immediately so it appears right away
                val savedItem = target.copy(remoteUrl = remote)
                val newId = libraryRepository.insert(savedItem)

                _uiState.value = _uiState.value.copy(
                    sourceAddingId = null,
                    sourceActionMessage = "Queued on TorBox",
                    sourceActionError = null,
                )

                // 3. Best-effort: request download URL and save the file
                val token = tokenProvider.getToken().orEmpty()
                if (token.isNotBlank()) {
                    torBoxRepository.requestDownloadUrl(token, torrentId).fold(
                        onSuccess = { downloadUrl ->
                            appStorageDownloader.downloadToAppStorage(
                                downloadUrl, downloadFileName(target)
                            ).fold(
                                onSuccess = { path ->
                                    // Update the saved item with the local file path
                                    libraryRepository.update(
                                        savedItem.copy(
                                            id = newId,
                                            localFilePath = path,
                                        )
                                    )
                                    _uiState.value = _uiState.value.copy(
                                        sourceActionMessage = "Ready to play",
                                    )
                                },
                                onFailure = { /* item is already in library, retry from detail page */ }
                            )
                        },
                        onFailure = { /* item is already in library, retry from detail page */ }
                    )
                }
            } else {
                // Direct download (non-magnet — TorBox proxy URL or direct file URL)
                appStorageDownloader.downloadToAppStorage(remote, downloadFileName(target)).fold(
                    onSuccess = { path ->
                        libraryRepository.insert(
                            target.copy(localFilePath = path, remoteUrl = remote)
                        )
                        _uiState.value = _uiState.value.copy(
                            sourceAddingId = null,
                            sourceActionMessage = "Saved to app storage",
                            sourceActionError = null,
                        )
                    },
                    onFailure = { error ->
                        _uiState.value = _uiState.value.copy(
                            sourceAddingId = null,
                            sourceActionError = error.message ?: "Failed to add source",
                            sourceActionMessage = null,
                        )
                    },
                )
            }
        }
    }

    private fun downloadFileName(item: LibraryItemEntity): String {
        val ext = when (item.format.name.uppercase()) {
            "EPUB" -> ".epub"
            "PDF" -> ".pdf"
            "MP3" -> ".mp3"
            "M4B" -> ".m4b"
            else -> ""
        }
        return "${item.title}_${item.author}$ext"
    }

    private fun LibraryItemEntity.matchesSourceItem(other: LibraryItemEntity): Boolean {
        return source == other.source &&
            sourceId == other.sourceId &&
            title == other.title &&
            author == other.author &&
            remoteUrl == other.remoteUrl
    }
}
