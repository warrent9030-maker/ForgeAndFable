package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedResolverTest {

    @Test
    fun settingsSpeedUsesSameAllowedAudiobookSpeeds() {
        assertEquals(
            listOf(0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f),
            PlaybackUx.audiobookSpeeds,
        )
        assertEquals(0.75f, PlaybackSpeedResolver.settingsSpeed(0.5f), 0.001f)
        assertEquals(1.25f, PlaybackSpeedResolver.settingsSpeed(1.3f), 0.001f)
        assertEquals(2.0f, PlaybackSpeedResolver.settingsSpeed(3.0f), 0.001f)
    }

    @Test
    fun activeItemSpeedPrefersPerItemOverrideOverGlobalDefault() {
        assertEquals(1.75f, PlaybackSpeedResolver.activeItemSpeed(1.75f, 1.0f), 0.001f)
    }

    @Test
    fun activeItemSpeedFallsBackToGlobalDefaultWhenNoOverrideExists() {
        assertEquals(1.5f, PlaybackSpeedResolver.activeItemSpeed(null, 1.5f), 0.001f)
    }
}
