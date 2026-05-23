package com.forgeandfable.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.player.ForgePlayerManager
import dagger.hilt.android.lifecycle.HiltViewModel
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
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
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
}
