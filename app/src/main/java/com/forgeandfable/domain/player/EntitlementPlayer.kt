package com.forgeandfable.domain.player

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.FlagSet
import androidx.media3.common.util.UnstableApi

/**
 * Expose this Player, never its delegate, to MediaSession or callers. In
 * particular, Media3 controllers can call setPlayWhenReady without the phone
 * coordinator. Automatic item transitions must cross the same boundary too.
 */
@OptIn(UnstableApi::class)
internal class EntitlementPlayer(
    private val delegate: Player,
    authorize: (Long) -> Boolean,
    endSession: () -> Unit,
    private val onAccessDenied: () -> Boolean,
    private val onExplicitEnd: () -> Unit,
) : ForwardingPlayer(delegate) {
    private val listeners = linkedSetOf<Player.Listener>()
    private var accessError: PlaybackException? = null
    private val gate = SessionPlaybackGate(authorize, endSession, ::reportDenied)

    init {
        delegate.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                gate.onSelectionChanged(itemId())
                // Includes automatic next-book transitions. Parts share a book ID.
                if (delegate.playWhenReady && !allowPlay()) delegate.pause()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    gate.end()
                } else if ((playbackState == Player.STATE_READY || playbackState == Player.STATE_BUFFERING) &&
                    delegate.playWhenReady && !allowPlay()
                ) {
                    delegate.pause()
                }
            }

            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                // Transient focus suppression can clear while playWhenReady stays
                // true, so this resume edge needs the same current-lease check.
                if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
                    delegate.playWhenReady && !allowPlay()
                ) {
                    delegate.pause()
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                // The delegate can resume after focus recovery without calling the
                // public Player and without changing STATE_READY or the item.
                if (playWhenReady && !allowPlay()) {
                    delegate.pause()
                    return
                }
                // Focus loss is not a user pause. Buffering/suppression also does
                // not end a lease. Headset removal does park the session.
                if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY) {
                    onExplicitEnd()
                    gate.end()
                }
            }
        })
    }

    override fun addListener(listener: Player.Listener) {
        listeners.add(listener)
        super.addListener(listener)
    }

    override fun removeListener(listener: Player.Listener) {
        listeners.remove(listener)
        super.removeListener(listener)
    }

    override fun getPlayerError(): PlaybackException? = accessError ?: super.getPlayerError()

    override fun play() {
        if (allowPlay()) delegate.play() else delegate.pause()
    }

    override fun setPlayWhenReady(playWhenReady: Boolean) {
        if (!playWhenReady) {
            onExplicitEnd()
            gate.end()
            delegate.playWhenReady = false
        } else if (allowPlay()) {
            delegate.playWhenReady = true
        } else {
            delegate.playWhenReady = false
        }
    }

    override fun pause() {
        onExplicitEnd()
        gate.end()
        delegate.pause()
    }

    override fun stop() {
        onExplicitEnd()
        gate.end()
        delegate.stop()
    }

    override fun clearMediaItems() {
        onExplicitEnd()
        gate.end()
        delegate.clearMediaItems()
    }

    override fun release() {
        onExplicitEnd()
        gate.end()
        super.release()
    }

    private fun itemId(): Long? = delegate.currentMediaItem?.mediaId?.let(AutoPlaybackResolver::libraryItemId)

    private fun allowPlay(): Boolean {
        val allowed = gate.requestPlay(itemId())
        if (allowed && accessError != null) {
            accessError = null
            listeners.toList().forEach { it.onPlayerErrorChanged(null) }
        }
        return allowed
    }

    private fun reportDenied() {
        if (!onAccessDenied()) return // Local storage is still loading; never flash a paywall.
        val error = PlaybackException(ACCESS_REQUIRED_MESSAGE, null, ERROR_CODE_ACCESS_REQUIRED)
        accessError = error
        // MediaSession relays this safe, non-commercial recovery message to car
        // hosts. No Activity, purchase flow or paywall is launched by a controller.
        listeners.toList().forEach {
            it.onPlayerErrorChanged(error)
            it.onPlayerError(error)
            it.onEvents(this, Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYER_ERROR).build()))
        }
    }

    companion object {
        const val ERROR_CODE_ACCESS_REQUIRED = 1_000_001
        const val ACCESS_REQUIRED_MESSAGE = "Open Forge & Fable on your phone to unlock listening."
    }
}
