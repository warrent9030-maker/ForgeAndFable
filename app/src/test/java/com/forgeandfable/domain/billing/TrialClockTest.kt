package com.forgeandfable.domain.billing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrialClockTest {
    @Test fun `trial is exactly thirty days with inclusive expiry boundary`() {
        val start = 1_000_000L
        val expiry = TrialPolicy.expiry(start)
        assertEquals(start + 2_592_000_000L, expiry)
        assertTrue(TrialPolicy.isActive(expiry, expiry - 1))
        assertFalse(TrialPolicy.isActive(expiry, expiry))
        assertFalse(TrialPolicy.isActive(expiry, expiry + 1))
        assertEquals(30, TrialPolicy.remainingDays(expiry, start))
        assertEquals(1, TrialPolicy.remainingDays(expiry, expiry - 1))
        assertEquals(0, TrialPolicy.remainingDays(expiry, expiry))
    }

    @Test fun `same identified boot counts sleep and ignores clock rollback`() {
        val anchor = TrialClockAnchor(100_000, 10_000, "boot-a")
        assertEquals(150_000, EffectiveTrialClock.advance(anchor, ClockReading(1, 60_000, "boot-a")).effectiveUtcMillis)
    }

    @Test fun `wall clock forward jump is latched after correction`() {
        val initial = TrialClockAnchor(100_000, 10_000, "boot-a")
        val jump = EffectiveTrialClock.advance(initial, ClockReading(9_000_000, 20_000, "boot-a"))
        val corrected = EffectiveTrialClock.advance(jump, ClockReading(100_000, 30_000, "boot-a"))
        assertEquals(9_010_000, corrected.effectiveUtcMillis)
    }

    @Test fun `different boot does not infer continuity from larger elapsed value`() {
        val anchor = TrialClockAnchor(100_000, 10_000, "boot-a")
        val reboot = EffectiveTrialClock.advance(anchor, ClockReading(1, 500_000, "boot-b"))
        assertEquals(100_000, reboot.effectiveUtcMillis)
        assertEquals(100_100, EffectiveTrialClock.advance(reboot, ClockReading(1, 500_100, "boot-b")).effectiveUtcMillis)
    }

    @Test fun `unknown and blank boot identities never prove same boot`() {
        for (identity in listOf(null, "")) {
            val anchor = TrialClockAnchor(100_000, 10_000, identity)
            assertEquals(100_000, EffectiveTrialClock.advance(anchor, ClockReading(1, 500_000, identity)).effectiveUtcMillis)
        }
    }

    @Test fun `elapsed time regression is not subtracted`() {
        val anchor = TrialClockAnchor(100_000, 50_000, "boot-a")
        assertEquals(100_000, EffectiveTrialClock.advance(anchor, ClockReading(1, 1, "boot-a")).effectiveUtcMillis)
    }

    @Test fun `timezone and DST cannot affect duration because values are UTC`() {
        val beforeDstUtc = 1_772_928_000_000L
        assertEquals(2_592_000_000L, TrialPolicy.expiry(beforeDstUtc) - beforeDstUtc)
    }

    @Test fun `clock arithmetic saturates instead of overflowing into a fresh trial`() {
        val anchor = TrialClockAnchor(Long.MAX_VALUE - 1, 0, "a")
        assertEquals(Long.MAX_VALUE, EffectiveTrialClock.advance(anchor, ClockReading(0, 100, "a")).effectiveUtcMillis)
        assertEquals(Long.MAX_VALUE, TrialPolicy.expiry(Long.MAX_VALUE - 1))
    }

    @Test fun `acknowledgement backoff is bounded`() {
        assertEquals(30_000, AcknowledgementRetryPolicy.delayMillis(1))
        assertEquals(60_000, AcknowledgementRetryPolicy.delayMillis(2))
        assertEquals(AcknowledgementRetryPolicy.MAX_DELAY_MILLIS, AcknowledgementRetryPolicy.delayMillis(Int.MAX_VALUE))
    }
}
