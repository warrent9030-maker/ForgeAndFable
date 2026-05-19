package com.forgeandfable.domain.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSessionService
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thin wrapper around ExoPlayer with a reactive interface the
 * ViewModels and Composables can observe.
 */
data class PlaybackState(
    val isPlaying: Boolean = false,
    val currentTitle: String = "",
    val currentAuthor: String = "",
    val currentChapter: String = "",
    val coverUrl: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val progressFraction: Float = 0f, // 0f … 1f
    val libraryItemId: Long? = null,
)

@OptIn(UnstableApi::class)
@Singleton
class ForgePlayerManager @Inject constructor(
    @ApplicationContext
    private val context: Context,
) {

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var progressTicker: Job? = null

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH) // audiobooks
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus = */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()

    init {
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _playbackState.value = _playbackState.value.copy(isPlaying = isPlaying)
                if (isPlaying) startProgressTicker() else {
                    updateProgressIfReady()
                    stopProgressTicker()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                updateProgressIfReady()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                updateProgressIfReady()
            }
        })
    }

    /**
     * Load and start playing a remote or local audio file with metadata.
     */
    fun loadAndPlay(
        url: String,
        title: String,
        author: String = "",
        chapter: String = "",
        coverUrl: String? = null,
        seekToMs: Long = 0L,
        libraryItemId: Long? = null,
    ) {
        ensurePlaybackService()
        val mediaUri = if (url.startsWith("/")) {
            Uri.fromFile(java.io.File(url))
        } else {
            Uri.parse(url)
        }
        val mediaItem = MediaItem.Builder()
            .setUri(mediaUri)
            .setMediaId(url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setArtist(author)
                    .setAlbumTitle(chapter)
                    .setArtworkUri(if (coverUrl != null) android.net.Uri.parse(coverUrl) else null)
                    .build()
            )
            .build()

        exoPlayer.apply {
            setMediaItem(mediaItem)
            prepare()
            play()
            if (seekToMs > 0L) seekTo(seekToMs)
        }

        _playbackState.value = PlaybackState(
            isPlaying = true,
            currentTitle = title,
            currentAuthor = author,
            currentChapter = chapter,
            coverUrl = coverUrl,
            libraryItemId = libraryItemId,
        )
        startProgressTicker()
    }

    fun play() {
        ensurePlaybackService()
        if (exoPlayer.playbackState == Player.STATE_READY ||
            exoPlayer.playbackState == Player.STATE_ENDED
        ) {
            exoPlayer.play()
        }
    }

    fun pause() {
        exoPlayer.pause()
    }

    fun stop() {
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        stopProgressTicker()
        _playbackState.value = PlaybackState()
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs)
    }

    fun seekBy(offsetMs: Long) {
        val currentPosition = exoPlayer.currentPosition.coerceAtLeast(0L)
        val requestedPosition = currentPosition + offsetMs
        val duration = exoPlayer.duration
        val newPos = if (duration > 0L) {
            requestedPosition.coerceIn(0L, duration)
        } else {
            requestedPosition.coerceAtLeast(0L)
        }
        exoPlayer.seekTo(newPos)
    }

    fun playbackSpeed(speed: Float) {
        exoPlayer.setPlaybackSpeed(speed)
    }

    fun release() {
        stopProgressTicker()
        exoPlayer.release()
    }

    // ── Private ─────────────────────────────────────────────────

    private fun updateProgressIfReady() {
        if (exoPlayer.playbackState == Player.STATE_READY ||
            exoPlayer.playbackState == Player.STATE_BUFFERING
        ) {
            val dur = exoPlayer.duration
            _playbackState.value = _playbackState.value.copy(
                positionMs = exoPlayer.currentPosition,
                durationMs = dur,
                progressFraction = if (dur > 0L) exoPlayer.currentPosition.toFloat() / dur else 0f,
                libraryItemId = _playbackState.value.libraryItemId,
            )
        }
    }

    private fun startProgressTicker() {
        if (progressTicker?.isActive == true) return
        progressTicker = scope.launch {
            while (true) {
                updateProgressIfReady()
                delay(1000L)
            }
        }
    }

    private fun stopProgressTicker() {
        progressTicker?.cancel()
        progressTicker = null
    }

    private fun ensurePlaybackService() {
        val intent = Intent(context, PlaybackService::class.java).apply {
            action = MediaSessionService.SERVICE_INTERFACE
        }
        context.startService(intent)
    }
}
