package com.forgeandfable.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.player.SleepTimerPreset
import com.forgeandfable.domain.player.VolumeBoost
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModel @Inject constructor(
    private val playerManager: ForgePlayerManager,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {
    val playbackState = playerManager.playbackState
    private val _bookmarks = MutableStateFlow<List<BookmarkEntity>>(emptyList())
    val bookmarks: StateFlow<List<BookmarkEntity>> = _bookmarks.asStateFlow()
    private val _bookmarkAddedEvent = MutableSharedFlow<Unit>()
    val bookmarkAddedEvent = _bookmarkAddedEvent.asSharedFlow()
    private var lastBookmarkTime = 0L

    val shakeResetEvent = playerManager.shakeResetEvent

    init {
        // Audit fix B5/B10: previous code started a new nested launch for
        // each libraryItemId change without cancelling the previous one,
        // leaking a flow collector per book switch. Using flatMapLatest on
        // the itemId stream ensures the previous bookmark observation is
        // cancelled the moment a new itemId arrives.
        viewModelScope.launch {
            playbackState
                .map { it.libraryItemId }
                .distinctUntilChanged()
                .flatMapLatest { itemId ->
                    if (itemId == null) {
                        flowOf(emptyList())
                    } else {
                        libraryRepository.observeBookmarks(itemId)
                    }
                }
                .collect { bookmarks ->
                    _bookmarks.value = bookmarks
                }
        }
    }

    fun togglePlayPause() {
        playerManager.togglePlayPause()
    }

    fun seekBy(offsetMs: Long) {
        playerManager.seekBy(offsetMs)
    }

    fun extendSleepTimer() {
        playerManager.extendSleepTimer(10)
    }

    fun seekTo(positionMs: Long) {
        playerManager.seekTo(positionMs)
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

    fun setVolumeBoost(boost: VolumeBoost) {
        playerManager.setVolumeBoost(boost)
    }

    fun addBookmark(note: String = "") {
        val state = playbackState.value
        val itemId = state.libraryItemId ?: return
        val now = System.currentTimeMillis()
        if (now - lastBookmarkTime < BOOKMARK_DEBOUNCE_MS) return
        lastBookmarkTime = now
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
            _bookmarkAddedEvent.emit(Unit)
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

    private companion object {
        const val BOOKMARK_DEBOUNCE_MS = 1_000L
    }
}
