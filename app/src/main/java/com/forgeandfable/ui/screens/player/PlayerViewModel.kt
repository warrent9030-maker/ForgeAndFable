package com.forgeandfable.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.domain.player.ForgePlayerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerManager: ForgePlayerManager,
) : ViewModel() {
    val playbackState = playerManager.playbackState

    private val _bookmarkAddedEvent = MutableSharedFlow<Unit>()
    val bookmarkAddedEvent = _bookmarkAddedEvent.asSharedFlow()

    private var lastBookmarkTime = 0L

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

    fun setSleepTimer(minutes: Int?) {
        playerManager.setSleepTimer(minutes)
    }

    fun addBookmark() {
        val now = System.currentTimeMillis()
        if (now - lastBookmarkTime < 1000L) return
        lastBookmarkTime = now

        val itemId = playbackState.value.libraryItemId ?: return
        playerManager.addBookmark(itemId)
        
        viewModelScope.launch {
            _bookmarkAddedEvent.emit(Unit)
        }
    }

    fun stop() {
        playerManager.stop()
    }
}
