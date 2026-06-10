package com.forgeandfable.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.player.SleepTimerPreset
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerManager: ForgePlayerManager,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    val playbackState = playerManager.playbackState
    private val _bookmarks = MutableStateFlow<List<BookmarkEntity>>(emptyList())
    val bookmarks: StateFlow<List<BookmarkEntity>> = _bookmarks.asStateFlow()
    private var observedItemId: Long? = null

    init {
        viewModelScope.launch {
            playbackState.collect { state ->
                val itemId = state.libraryItemId
                if (itemId != null && itemId != observedItemId) {
                    observedItemId = itemId
                    launch {
                        libraryRepository.observeBookmarks(itemId).collect { bookmarks ->
                            _bookmarks.value = bookmarks
                        }
                    }
                } else if (itemId == null) {
                    observedItemId = null
                    _bookmarks.value = emptyList()
                }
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

    fun seekToChapter(index: Int) {
        playerManager.seekToChapter(index)
    }

    fun cyclePlaybackSpeed() {
        playerManager.cyclePlaybackSpeed()
    }

    fun selectPlaybackSpeed(speed: Float) {
        playerManager.setPlaybackSpeed(speed)
    }

    fun setSleepTimer(preset: SleepTimerPreset) {
        playerManager.setSleepTimer(preset)
    }

    fun addBookmark(note: String = "") {
        val state = playbackState.value
        val itemId = state.libraryItemId ?: return
        viewModelScope.launch {
            libraryRepository.addOrUpdateBookmark(
                BookmarkEntity(
                    libraryItemId = itemId,
                    mediaType = MediaType.AUDIOBOOK,
                    positionMs = state.positionMs,
                    chapterIndex = state.currentChapterIndex.coerceAtLeast(0),
                    label = state.currentChapter.ifBlank { PlaybackUx.formatTime(state.positionMs) },
                    note = note,
                ),
            )
        }
    }

    fun updateBookmarkNote(bookmark: BookmarkEntity, note: String) {
        viewModelScope.launch {
            libraryRepository.updateBookmark(bookmark.copy(note = note))
        }
    }

    fun deleteBookmark(bookmarkId: Long) {
        viewModelScope.launch {
            libraryRepository.deleteBookmark(bookmarkId)
        }
    }

    fun jumpToBookmark(bookmark: BookmarkEntity) {
        playerManager.seekTo(bookmark.positionMs)
    }

    fun stop() {
        playerManager.stop()
    }
}
