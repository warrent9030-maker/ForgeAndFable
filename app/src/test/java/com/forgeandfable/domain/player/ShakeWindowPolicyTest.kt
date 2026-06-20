package com.forgeandfable.domain.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShakeWindowPolicyTest {

    @Test
    fun noWindowIsAlwaysActive() {
        assertTrue(ShakeWindowPolicy.isActive(null, null, 12))
        assertTrue(ShakeWindowPolicy.isActive(7, null, 12))
        assertTrue(ShakeWindowPolicy.isActive(null, 22, 12))
    }

    @Test
    fun sameStartAndEndIsAlwaysActive() {
        assertTrue(ShakeWindowPolicy.isActive(22, 22, 12))
    }

    @Test
    fun normalRangeMatchesHoursFromStartUpToEnd() {
        // 7..22 → active at 07:00 up to (but not including) 22:00
        assertTrue(ShakeWindowPolicy.isActive(7, 22, 7))
        assertTrue(ShakeWindowPolicy.isActive(7, 22, 12))
        assertTrue(ShakeWindowPolicy.isActive(7, 22, 21))
        assertFalse(ShakeWindowPolicy.isActive(7, 22, 22))
        assertFalse(ShakeWindowPolicy.isActive(7, 22, 6))
    }

    @Test
    fun wrapAroundRangeMatchesEveningAndEarlyHours() {
        // 22..7 → active 22:00-23:59 and 00:00-06:59
        assertTrue(ShakeWindowPolicy.isActive(22, 7, 22))
        assertTrue(ShakeWindowPolicy.isActive(22, 7, 23))
        assertTrue(ShakeWindowPolicy.isActive(22, 7, 0))
        assertTrue(ShakeWindowPolicy.isActive(22, 7, 6))
        assertFalse(ShakeWindowPolicy.isActive(22, 7, 7))
        assertFalse(ShakeWindowPolicy.isActive(22, 7, 12))
        assertFalse(ShakeWindowPolicy.isActive(22, 7, 21))
    }
}
