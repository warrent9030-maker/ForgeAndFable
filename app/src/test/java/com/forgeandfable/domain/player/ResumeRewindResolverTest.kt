package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeRewindResolverTest {

    @Test
    fun allowedSecondsIncludeOffAndCommonRewindChoices() {
        assertEquals(listOf(0, 10, 15, 20, 30), ResumeRewindResolver.allowedSeconds)
    }

    @Test
    fun unsupportedSecondsFallBackToDefault() {
        assertEquals(10, ResumeRewindResolver.settingsSeconds(-5))
        assertEquals(10, ResumeRewindResolver.settingsSeconds(12))
        assertEquals(10, ResumeRewindResolver.settingsSeconds(60))
    }

    @Test
    fun labelsUseOffForZeroAndSecondsForEnabledValues() {
        assertEquals("Off", ResumeRewindResolver.label(0))
        assertEquals("15s", ResumeRewindResolver.label(15))
    }
}
