package com.forgeandfable.domain.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningPositionRecoveryPolicyTest {
    @Test
    fun `records first valid checkpoint and item changes`() {
        assertTrue(ListeningPositionRecoveryPolicy.shouldRecord(null, null, 1, 10_000, 100_000))
        assertTrue(ListeningPositionRecoveryPolicy.shouldRecord(1, 10_000, 2, 10_000, 100_000))
    }

    @Test
    fun `requires meaningful forward or backward movement`() {
        assertFalse(ListeningPositionRecoveryPolicy.shouldRecord(1, 10_000, 1, 39_999, 100_000))
        assertTrue(ListeningPositionRecoveryPolicy.shouldRecord(1, 10_000, 1, 40_000, 100_000))
        assertTrue(ListeningPositionRecoveryPolicy.shouldRecord(1, 50_000, 1, 20_000, 100_000))
    }

    @Test
    fun `rejects invalid positions and duration`() {
        assertFalse(ListeningPositionRecoveryPolicy.shouldRecord(null, null, 1, -1, 100_000))
        assertFalse(ListeningPositionRecoveryPolicy.shouldRecord(null, null, 1, 1, 0))
        assertFalse(ListeningPositionRecoveryPolicy.shouldRecord(null, null, 1, 101_000, 100_000))
    }
}
