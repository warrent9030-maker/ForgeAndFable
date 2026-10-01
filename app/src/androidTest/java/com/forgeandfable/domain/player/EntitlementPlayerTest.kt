package com.forgeandfable.domain.player

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.domain.billing.EntitlementState
import com.forgeandfable.domain.billing.MediaMode
import com.forgeandfable.domain.billing.SessionLeaseController
import com.forgeandfable.domain.billing.TrialStatus
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Device coverage for the actual Player exposed to Media3, without a decoder/network dependency. */
@RunWith(AndroidJUnit4::class)
class EntitlementPlayerTest {
    private val raw = RecordingPlayer()
    private val sessions = SessionLeaseController()
    private var access = EntitlementState(loading = false, trialStatus = TrialStatus.ACTIVE)
    private var denials = 0
    private var explicitEnds = 0
    private val player = EntitlementPlayer(
        delegate = raw.player,
        authorize = { sessions.authorize(it, MediaMode.AUDIO, access) },
        endSession = { sessions.end(mode = MediaMode.AUDIO) },
        onAccessDenied = { denials++; true },
        onExplicitEnd = { explicitEnds++ },
    )

    @Test fun preparedBeforeExpiryCannotStartFromMedia3AfterExpiry() {
        raw.select(11)
        player.prepare()
        assertFalse(sessions.hasLease(11, MediaMode.AUDIO))
        expire()
        player.playWhenReady = true
        assertFalse(raw.playWhenReady)
        assertEquals(1, denials)
        assertEquals(EntitlementPlayer.ERROR_CODE_ACCESS_REQUIRED, player.playerError?.errorCode)
    }

    @Test fun directPlayAndSetPlayWhenReadyUseTheSameGate() {
        raw.select(11)
        expire()
        player.play()
        player.playWhenReady = true
        assertFalse(raw.playWhenReady)
        assertEquals(2, denials)
    }

    @Test fun chaptersAndTransientSuppressionRetainTheCurrentLease() {
        raw.select(11)
        player.play()
        expire()
        raw.select(11, part = 1)
        raw.listeners.forEach { it.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS) }
        raw.listeners.forEach { it.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_NONE) }
        player.play()
        assertTrue(raw.playWhenReady)
        assertEquals(0, denials)
    }

    @Test fun rawFocusResumeAfterModeSwitchAndExpiryCannotBypassGate() {
        raw.select(11)
        player.play()
        raw.changePlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        assertTrue(sessions.authorize(22, MediaMode.READER, access, Any()))
        expire()

        // No item or playback-state callback: the delegate is still STATE_READY.
        raw.changePlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)

        assertFalse(raw.playWhenReady)
        assertFalse(sessions.hasLease(11, MediaMode.AUDIO))
        assertEquals(1, denials)
    }

    @Test fun rawFocusResumeWithIntactLeaseContinuesAfterExpiry() {
        raw.select(11)
        player.play()
        raw.changePlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
        expire()

        raw.changePlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)

        assertTrue(raw.playWhenReady)
        assertTrue(sessions.hasLease(11, MediaMode.AUDIO))
        assertEquals(0, denials)
        assertEquals(0, explicitEnds)
    }

    @Test fun suppressionOnlyResumeAfterModeSwitchAndExpiryCannotBypassGate() {
        raw.select(11)
        player.play()
        raw.changeSuppression(Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS)
        assertTrue(sessions.authorize(22, MediaMode.READER, access, Any()))
        expire()

        // playWhenReady remains true and no state/item transition occurs.
        raw.changeSuppression(Player.PLAYBACK_SUPPRESSION_REASON_NONE)

        assertFalse(raw.playWhenReady)
        assertFalse(sessions.hasLease(11, MediaMode.AUDIO))
        assertEquals(1, denials)
    }

    @Test fun notificationPauseBeforeExpiryEndsTheLease() {
        raw.select(11)
        player.play()
        player.pause()
        expire()
        player.play()
        assertFalse(raw.playWhenReady)
        assertEquals(1, explicitEnds)
    }

    @Test fun media3FalseSetterEndsTheLeaseAndRecoveryIntent() {
        raw.select(11)
        player.play()
        player.playWhenReady = false
        expire()
        player.playWhenReady = true
        assertFalse(raw.playWhenReady)
        assertEquals(1, explicitEnds)
    }

    @Test fun automaticNextBookCannotTransferAnExpiredLease() {
        raw.select(11)
        player.play()
        expire()
        raw.select(12)
        assertFalse(raw.playWhenReady)
        assertFalse(sessions.hasLease(12, MediaMode.AUDIO))
    }

    @Test fun bookEndAndStopRequireNewAuthorization() {
        raw.select(11)
        player.play()
        expire()
        raw.listeners.forEach { it.onPlaybackStateChanged(Player.STATE_ENDED) }
        player.play()
        assertFalse(raw.playWhenReady)
        player.stop()
        assertEquals(1, explicitEnds)
    }

    private fun expire() { access = access.copy(trialStatus = TrialStatus.EXPIRED) }

    private class RecordingPlayer {
        val listeners = mutableListOf<Player.Listener>()
        var playWhenReady = false
        private var currentItem: MediaItem? = null
        val player: Player = Proxy.newProxyInstance(
            Player::class.java.classLoader,
            arrayOf(Player::class.java),
        ) { _, method, args ->
            when (method.name) {
                "addListener" -> { listeners.add(args!![0] as Player.Listener); null }
                "removeListener" -> { listeners.remove(args!![0] as Player.Listener); null }
                "getCurrentMediaItem" -> currentItem
                "getPlayWhenReady", "isPlaying" -> playWhenReady
                "setPlayWhenReady" -> { playWhenReady = args!![0] as Boolean; null }
                "play" -> { playWhenReady = true; null }
                "pause", "stop" -> { playWhenReady = false; null }
                "getPlaybackState" -> Player.STATE_READY
                "getPlayerError" -> null
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> 0L
                    java.lang.Float.TYPE -> 0f
                    else -> null
                }
            }
        } as Player

        fun changePlayWhenReady(value: Boolean, reason: Int) {
            playWhenReady = value
            listeners.toList().forEach { it.onPlayWhenReadyChanged(value, reason) }
        }

        fun changeSuppression(reason: Int) {
            listeners.toList().forEach { it.onPlaybackSuppressionReasonChanged(reason) }
        }

        fun select(id: Long, part: Int = 0) {
            currentItem = MediaItem.Builder().setMediaId(AutoPlaybackResolver.partMediaId(id, part)).build()
            listeners.toList().forEach { it.onMediaItemTransition(currentItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) }
        }
    }
}
