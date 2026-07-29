package com.forgeandfable.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerVisibilityTest {
    @Test
    fun `shows while playing or when media is loaded`() {
        assertTrue(MiniPlayerVisibility.shouldShow(isPlaying = true, durationMs = 0L))
        assertTrue(MiniPlayerVisibility.shouldShow(isPlaying = false, durationMs = 1_000L))
    }

    @Test
    fun `hides after stop clears playback duration`() {
        assertFalse(MiniPlayerVisibility.shouldShow(isPlaying = false, durationMs = 0L))
    }
}
