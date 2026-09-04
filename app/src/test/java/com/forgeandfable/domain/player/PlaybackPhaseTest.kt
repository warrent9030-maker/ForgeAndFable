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
}
