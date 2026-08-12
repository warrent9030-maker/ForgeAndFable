package com.forgeandfable.domain.player

import androidx.media3.common.Player
import com.forgeandfable.domain.player.ForgePlayerManager.FinishedPlaybackRestartPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinishedPlaybackRestartPolicyTest {

    @Test
    fun `a finished book restarts rather than resuming at the end`() {
        // A player parked at ENDED ignores play(), so it never becomes playing
        // and the foreground service it started is never given a notification.
        assertTrue(FinishedPlaybackRestartPolicy.shouldRestartFromStart(Player.STATE_ENDED))
    }

    @Test
    fun `a part-way book resumes where it left off`() {
        assertFalse(FinishedPlaybackRestartPolicy.shouldRestartFromStart(Player.STATE_READY))
        assertFalse(FinishedPlaybackRestartPolicy.shouldRestartFromStart(Player.STATE_BUFFERING))
        assertFalse(FinishedPlaybackRestartPolicy.shouldRestartFromStart(Player.STATE_IDLE))
    }
}
