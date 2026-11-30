package com.forgeandfable.domain.player

import androidx.media3.common.Player
import org.junit.Assert.*
import org.junit.Test

class PlaybackPhaseTest {
    @Test fun `buffering and pause use playback intent rather than isPlaying alone`() {
        assertEquals(PlaybackPhase.BUFFERING, PlaybackPhase.fromPlayer(Player.STATE_BUFFERING, false, true))
        assertEquals(PlaybackPhase.PAUSED, PlaybackPhase.fromPlayer(Player.STATE_BUFFERING, false, false))
        assertEquals(PlaybackPhase.PAUSED, PlaybackPhase.fromPlayer(Player.STATE_READY, false, false))
        assertEquals(PlaybackPhase.PLAYING, PlaybackPhase.fromPlayer(Player.STATE_READY, true, true))
        assertEquals(PlaybackPhase.ENDED, PlaybackPhase.fromPlayer(Player.STATE_ENDED, false, true))
    }

    @Test fun `an ended book offers Play even though playWhenReady stays true`() {
        // WAR-52: Media3 keeps playWhenReady true in STATE_ENDED; showing Pause
        // made the first tap only flip the icon.
        val ended = PlaybackState(
            playWhenReady = true,
            phase = PlaybackPhase.fromPlayer(Player.STATE_ENDED, false, true),
        )
        assertFalse(ended.showsPauseButton)
    }

    @Test fun `pause shows while playing, buffering or waiting for focus`() {
        listOf(PlaybackPhase.PLAYING, PlaybackPhase.BUFFERING, PlaybackPhase.SUPPRESSED).forEach { phase ->
            assertTrue(phase.name, PlaybackState(playWhenReady = true, phase = phase).showsPauseButton)
        }
        assertFalse(PlaybackState(playWhenReady = false, phase = PlaybackPhase.PAUSED).showsPauseButton)
    }

    @Test fun `a stopped player offers Play and hides the mini player`() {
        // WAR-54: Media3's stop() leaves playWhenReady true, and the next
        // phase publish wrote it back over the reset state with phase IDLE.
        val stopped = PlaybackState(
            playWhenReady = true,
            phase = PlaybackPhase.fromPlayer(Player.STATE_IDLE, false, true),
        )
        assertEquals(PlaybackPhase.IDLE, stopped.phase)
        assertFalse(stopped.showsPauseButton)
        assertFalse(
            com.forgeandfable.ui.components.MiniPlayerVisibility.shouldShow(
                isPlaying = stopped.showsPauseButton,
                durationMs = stopped.durationMs,
                hasTitle = stopped.currentTitle.isNotBlank(),
            ),
        )
    }

    @Test fun `the reset state after stop is not playing`() {
        val reset = PlaybackState()
        assertFalse(reset.playWhenReady)
        assertFalse(reset.showsPauseButton)
    }
}
