package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackControlPolicyTest {
    @Test
    fun invalidIntervalsResolveToNearestAllowedValue() {
        assertEquals(10, PlaybackControlPolicy.validSeconds(-1))
        assertEquals(15, PlaybackControlPolicy.validSeconds(17))
        assertEquals(60, PlaybackControlPolicy.validSeconds(999))
    }

    @Test
    fun labelsUseResolvedSeconds() {
        assertEquals("30s", PlaybackControlPolicy.label(30))
        assertEquals("Forward 45 seconds", PlaybackControlPolicy.accessibilityLabel("Forward", 44))
    }

    @Test
    fun fixedTimerExtendsFromExistingEndTimestamp() {
        assertEquals(1_700L, SleepTimerPolicy.extendedEndAt(1_100L, 1_000L, 600L))
    }

    @Test
    fun extensionSaturatesInsteadOfOverflowing() {
        assertEquals(Long.MAX_VALUE, SleepTimerPolicy.extendedEndAt(Long.MAX_VALUE - 5L, 1_000L, 600L))
    }

    @Test
    fun extensionDoesNothingForMissingExpiredOrInvalidTimer() {
        assertNull(SleepTimerPolicy.extendedEndAt(null, 1_000L, 600L))
        assertNull(SleepTimerPolicy.extendedEndAt(1_000L, 1_000L, 600L))
        assertNull(SleepTimerPolicy.extendedEndAt(1_100L, 1_000L, 0L))
    }
}
