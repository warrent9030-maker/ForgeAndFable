package com.forgeandfable.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.player.ForgePlayerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val playerManager: ForgePlayerManager,
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private var progressSaveJob: Job? = null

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

        // Observe player state — start/stop periodic save when playing changes
        viewModelScope.launch {
            playerManager.playbackState.collect { state ->
                _uiState.value = _uiState.value.copy(isPlaying = state.isPlaying)

                // Save progress when playback is paused (not on every position tick)
                if (!state.isPlaying && _uiState.value.nowPlayingItemId != null) {
                    saveCurrentProgress()
                }
            }
        }
    }

    /** Handle item tap: play local audiobooks, open audiobook details otherwise, navigate to reader for ebooks. */
    fun onItemTap(
        item: LibraryItemEntity,
        onNavigateToReader: (Long) -> Unit,
        onNavigateToBookDetail: (Long) -> Unit,
    ) {
        if (item.mediaType.name == "AUDIOBOOK") {
            if (item.localFilePath.isNullOrBlank()) {
                onNavigateToBookDetail(item.id)
            } else {
                playItem(item)
            }
        } else {
            onNavigateToReader(item.id)
        }
    }

    /** Start playback immediately. */
    fun playItem(item: LibraryItemEntity) {
        val url = item.localFilePath ?: item.remoteUrl
        if (url.isNullOrBlank()) return

        val existingProgress = _uiState.value.items
            .find { wp -> wp.item.id == item.id }
            ?.progress

        playerManager.loadAndPlay(
            url = url,
            title = item.title,
            author = item.author,
            coverUrl = item.coverUrl,
            seekToMs = existingProgress?.positionMs ?: 0L,
        )
        _uiState.value = _uiState.value.copy(nowPlayingItemId = item.id)

        // Start periodic progress saving every 10 seconds
        progressSaveJob?.cancel()
        progressSaveJob = viewModelScope.launch {
            while (true) {
                delay(10_000L)
                saveCurrentProgress()
            }
        }
    }

    fun togglePlayPause() {
        playerManager.togglePlayPause()
    }

    fun seekBy(offsetMs: Long) {
        playerManager.seekBy(offsetMs)
    }

    fun removeItem(item: LibraryItemEntity) {
        viewModelScope.launch {
            if (_uiState.value.nowPlayingItemId == item.id) {
                playerManager.pause()
                progressSaveJob?.cancel()
                _uiState.value = _uiState.value.copy(nowPlayingItemId = null)
            }
            libraryRepository.delete(item.id)
        }
    }

    /** Persist current playback position to Room. */
    private fun saveCurrentProgress() {
        val itemId = _uiState.value.nowPlayingItemId ?: return
        val state = playerManager.playbackState.value
        if (state.durationMs <= 0L) return
        val fraction = if (state.durationMs > 0L) {
            state.positionMs.toDouble() / state.durationMs
        } else 0.0
        viewModelScope.launch {
            libraryRepository.saveProgress(itemId, fraction, state.positionMs)
        }
    }

    /** Synchronous version for final save in onCleared. */
    private suspend fun saveCurrentProgressSuspend() {
        val itemId = _uiState.value.nowPlayingItemId ?: return
        val state = playerManager.playbackState.value
        if (state.durationMs <= 0L) return
        val fraction = if (state.durationMs > 0L) {
            state.positionMs.toDouble() / state.durationMs
        } else 0.0
        libraryRepository.saveProgress(itemId, fraction, state.positionMs)
    }

    override fun onCleared() {
        progressSaveJob?.cancel()
        // Final save; the singleton player is app/service-owned and may continue across screens.
        kotlinx.coroutines.runBlocking {
            saveCurrentProgressSuspend()
        }
        super.onCleared()
    }
}
