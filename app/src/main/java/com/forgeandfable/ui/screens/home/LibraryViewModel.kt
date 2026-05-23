package com.forgeandfable.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.player.ForgePlayerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val items: List<LibraryWithProgress> = emptyList(),
    val libraryEntries: List<LibraryDisplayEntry> = emptyList(),
    val inProgressItems: List<LibraryWithProgress> = emptyList(),
    val isLoading: Boolean = true,
    val nowPlayingItemId: Long? = null,
    val isPlaying: Boolean = false,
    val torBoxInboxItems: List<TorBoxTorrent> = emptyList(),
    val torBoxInboxLoading: Boolean = false,
    val torBoxInboxEnabled: Boolean = false,
    val torBoxInboxError: String? = null,
    val torBoxAddedItemId: String? = null,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val torBoxRepository: TorBoxRepository,
    private val userSettingsDao: UserSettingsDao,
    private val tokenProvider: TokenProvider,
    val playerManager: ForgePlayerManager,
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
                    libraryEntries = LibrarySeriesMapper.libraryEntriesFor(items),
                    inProgressItems = inProgress,
                    isLoading = false,
                )
            }
        }

        viewModelScope.launch {
            userSettingsDao.observe().collect { settings ->
                val torBoxEnabled = settings?.torBoxEnabled == true
                val current = _uiState.value
                _uiState.value = current.copy(
                    torBoxInboxEnabled = torBoxEnabled,
                    torBoxInboxItems = if (torBoxEnabled) current.torBoxInboxItems else emptyList(),
                    torBoxInboxError = if (torBoxEnabled) current.torBoxInboxError else null,
                    torBoxInboxLoading = if (torBoxEnabled) current.torBoxInboxLoading else false,
                )
                if (torBoxEnabled) {
                    loadTorBoxInbox()
                }
            }
        }

        // Observe player state — start/stop periodic save when playing changes
        viewModelScope.launch {
            playerManager.playbackState.collect { state ->
                _uiState.value = _uiState.value.copy(isPlaying = state.isPlaying)
            }
        }
    }

    /** Handle item tap: open details so playback, sources, and download state are available. */
    fun onItemTap(
        item: LibraryItemEntity,
        onNavigateToBookDetail: (Long) -> Unit,
    ) {
        onNavigateToBookDetail(item.id)
    }

    /** Start playback immediately. */
    fun playItem(item: LibraryItemEntity) {
        val url = item.localFilePath ?: item.remoteUrl
        if (url.isNullOrBlank()) return

        viewModelScope.launch {
            val existingProgress = _uiState.value.items
                .find { wp -> wp.item.id == item.id }
                ?.progress
            val audibleChapters = audibleRepository.fetchChaptersForItem(item)

            playerManager.loadAndPlay(
                url = url,
                title = item.title,
                author = item.author,
                coverUrl = item.coverUrl,
                seekToMs = existingProgress?.positionMs ?: 0L,
                libraryItemId = item.id,
                chapterTitles = audibleChapters,
            )
            _uiState.value = _uiState.value.copy(nowPlayingItemId = item.id)
        }

    }

    fun loadTorBoxInbox() {
        viewModelScope.launch {
            val token = tokenProvider.getToken()
            if (token.isNullOrBlank()) {
                _uiState.value = _uiState.value.copy(
                    torBoxInboxItems = emptyList(),
                    torBoxInboxLoading = false,
                    torBoxInboxError = "Add your TorBox API key in Settings to show the inbox.",
                )
                return@launch
            }

            _uiState.value = _uiState.value.copy(
                torBoxInboxLoading = true,
                torBoxInboxError = null,
            )
            torBoxRepository.fetchRawTorrents().fold(
                onSuccess = { torrents ->
                    val browseableBooks = torBoxRepository.filterBrowseableBookTorrents(torrents)
                    _uiState.value = _uiState.value.copy(
                        torBoxInboxItems = browseableBooks,
                        torBoxInboxLoading = false,
                        torBoxInboxError = if (browseableBooks.isEmpty()) {
                            "No book or audiobook torrents found in TorBox."
                        } else {
                            null
                        },
                    )
                },
                onFailure = { error ->
                    _uiState.value = _uiState.value.copy(
                        torBoxInboxItems = emptyList(),
                        torBoxInboxLoading = false,
                        torBoxInboxError = torBoxFailureMessage(error),
                    )
                },
            )
        }
    }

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
                    torBoxAddedItemId = "${torrent.id}",
                )
                delay(2000)
                _uiState.value = _uiState.value.copy(torBoxAddedItemId = null)
            }
        }
    }

    fun togglePlayPause() {
        playerManager.togglePlayPause()
    }

    fun seekBy(offsetMs: Long) {
        playerManager.seekBy(offsetMs)
    }

    fun previousChapter() {
        playerManager.seekToPreviousChapter()
    }

    fun nextChapter() {
        playerManager.seekToNextChapter()
    }

    fun stopPlayback() {
        playerManager.stop()
        _uiState.value = _uiState.value.copy(nowPlayingItemId = null)
    }

    fun removeItem(item: LibraryItemEntity) {
        viewModelScope.launch {
            if (_uiState.value.nowPlayingItemId == item.id) {
                playerManager.pause()
                _uiState.value = _uiState.value.copy(nowPlayingItemId = null)
            }
            libraryRepository.delete(item.id)
        }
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
}
