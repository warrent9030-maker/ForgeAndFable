package com.forgeandfable.domain.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundPromotionPolicyTest {
    @Test
    fun promotionFailureRetriesOnlyWithinBoundedWindow() {
        assertTrue(ForegroundPromotionPolicy.shouldRetry(0))
        assertTrue(ForegroundPromotionPolicy.shouldRetry(1))
        assertTrue(ForegroundPromotionPolicy.shouldRetry(2))
        assertFalse(ForegroundPromotionPolicy.shouldRetry(3))
        assertFalse(ForegroundPromotionPolicy.shouldRetry(10))
    }
}
