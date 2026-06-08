package com.forgeandfable.ui.screens.player

import androidx.lifecycle.ViewModel
import com.forgeandfable.domain.player.ForgePlayerManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel @Inject constructor(
    private val playerManager: ForgePlayerManager,
) : ViewModel() {
    val playbackState = playerManager.playbackState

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
        playerManager.addBookmark()
    }

    fun stop() {
        playerManager.stop()
    }
}
