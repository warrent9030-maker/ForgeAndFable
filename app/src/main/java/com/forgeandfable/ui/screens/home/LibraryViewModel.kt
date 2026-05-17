package com.forgeandfable.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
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
    val inProgressItems: List<LibraryWithProgress> = emptyList(),
    val isLoading: Boolean = true,
    val nowPlayingItemId: Long? = null,
    val isPlaying: Boolean = false,
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val libraryRepository: LibraryRepository,
    private val playerManager: ForgePlayerManager,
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
                    inProgressItems = inProgress,
                    isLoading = false,
                )
            }
        }

        // Observe player state for mini-player sync
        viewModelScope.launch {
            playerManager.playbackState.collect { state ->
                _uiState.value = _uiState.value.copy(
                    isPlaying = state.isPlaying,
                )
            }
        }
    }

    /** Handle item tap: play audiobooks, navigate to reader for ebooks. */
    fun onItemTap(item: LibraryItemEntity, onNavigateToReader: (Long) -> Unit) {
        if (item.mediaType.name == "AUDIOBOOK") {
            playItem(item)
        } else {
            onNavigateToReader(item.id)
        }
    }

    /** Start playback immediately. */
    fun playItem(item: LibraryItemEntity) {
        val url = item.remoteUrl ?: item.localFilePath
        if (url.isNullOrBlank()) return

        playerManager.loadAndPlay(
            url = url,
            title = item.title,
            author = item.author,
            coverUrl = item.coverUrl,
            seekToMs = (_uiState.value.items
                .find { wp -> wp.item.id == item.id }
                ?.progress?.positionMs) ?: 0L,
        )
        _uiState.value = _uiState.value.copy(nowPlayingItemId = item.id)
    }

    fun togglePlayPause() {
        playerManager.togglePlayPause()
    }

    fun seekBy(offsetMs: Long) {
        playerManager.seekBy(offsetMs)
    }
}
