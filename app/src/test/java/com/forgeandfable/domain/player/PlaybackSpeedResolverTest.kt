package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedResolverTest {

    @Test
    fun settingsSpeedUsesSameAllowedAudiobookSpeeds() {
        assertEquals(
            (5..30).map { it / 10f },
            PlaybackUx.audiobookSpeeds,
        )
        assertEquals(0.5f, PlaybackSpeedResolver.settingsSpeed(0.5f), 0.001f)
        assertEquals(1.3f, PlaybackSpeedResolver.settingsSpeed(1.3f), 0.001f)
        assertEquals(3.0f, PlaybackSpeedResolver.settingsSpeed(3.0f), 0.001f)
    }

    @Test
    fun settingsSpeedPreservesOneTenthGranularity() {
        // Regression guard: settingsSpeed() must not re-quantize an already
        // resolved 0.1x speed back to a coarser step.
        assertEquals(1.3f, PlaybackSpeedResolver.settingsSpeed(1.3f), 0.001f)
        assertEquals(1.7f, PlaybackSpeedResolver.settingsSpeed(1.75f), 0.001f)
        assertEquals(2.2f, PlaybackSpeedResolver.settingsSpeed(2.2f), 0.001f)
    }

    @Test
    fun activeItemSpeedPrefersPerItemOverrideOverGlobalDefault() {
        assertEquals(1.7f, PlaybackSpeedResolver.activeItemSpeed(1.75f, 1.0f), 0.001f)
    }

    @Test
    fun activeItemSpeedFallsBackToGlobalDefaultWhenNoOverrideExists() {
        assertEquals(1.5f, PlaybackSpeedResolver.activeItemSpeed(null, 1.5f), 0.001f)
    }
}
