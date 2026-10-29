package com.forgeandfable.domain.player

import androidx.media3.common.Player
import androidx.media3.common.PlaybackException

enum class PlaybackPhase {
    IDLE, BUFFERING, PLAYING, PAUSED, SUPPRESSED, RECONNECTING, ENDED, FAILED;

    companion object {
        fun fromPlayer(state: Int, playing: Boolean, playWhenReady: Boolean, suppressed: Boolean = false): PlaybackPhase = when {
            state == Player.STATE_ENDED -> ENDED
            playing -> PLAYING
            playWhenReady && suppressed -> SUPPRESSED
            state == Player.STATE_BUFFERING && playWhenReady -> BUFFERING
            state == Player.STATE_READY || state == Player.STATE_BUFFERING -> PAUSED
            else -> IDLE
        }
    }
}

/**
 * Whether the play/pause control should offer Pause. Media3 keeps
 * playWhenReady true once a book ends (WAR-52) and after stop() (WAR-54), so
 * playWhenReady alone showed Pause on a book that was not going to play.
 * An ended or idle player offers Play.
 */
val PlaybackState.showsPauseButton: Boolean
    get() = playWhenReady && phase != PlaybackPhase.ENDED && phase != PlaybackPhase.IDLE

val PlaybackState.statusMessage: String?
    get() = when (phase) {
        PlaybackPhase.SUPPRESSED -> "Playback is waiting for audio focus. Another app may be using audio."
        PlaybackPhase.BUFFERING -> "Buffering audio… You can pause while waiting."
        PlaybackPhase.RECONNECTING -> if (playWhenReady) "Refreshing the stream…" else "Refreshing the stream · playback paused"
        PlaybackPhase.FAILED -> playbackError ?: "Playback stopped. Retry or choose another source."
        PlaybackPhase.ENDED -> upNext?.let { "Up next: ${it.title} in ${it.secondsLeft}s" } ?: upNextError
        else -> null
    }

object PlaybackFailureMessages {
    fun message(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> "Connection lost. Check your connection, then retry."
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "The stream stopped responding. Retry or choose another source."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "The audio link could not be played. Retry to request a fresh link, or choose another source."
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The audio file is missing. Download it again or choose another source."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> "This audio format could not be played. Choose another source."
        else -> "Playback stopped. Retry or choose another source. Your listening position is saved."
    }
}
