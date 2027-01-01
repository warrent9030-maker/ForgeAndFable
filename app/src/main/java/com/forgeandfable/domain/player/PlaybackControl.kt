package com.forgeandfable.domain.player

import kotlinx.coroutines.flow.StateFlow

/**
 * The playback surface a detail screen needs. Keeps the screen's state owner
 * decoupled from the Media3-backed player while still driving play/pause, seek
 * and stop from the same controls.
 */
interface PlaybackControl {
    val playbackState: StateFlow<PlaybackState>
    fun stop()
    fun togglePlayPause()
    fun seekBy(offsetMs: Long)
}
