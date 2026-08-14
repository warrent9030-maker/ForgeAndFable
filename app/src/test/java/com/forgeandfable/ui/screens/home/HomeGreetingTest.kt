package com.forgeandfable.ui.screens.home

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGreetingTest {
    @Test fun greetingCoversEveryHourOfTheDay() {
        val greetings = (0..23).map(::greetingForHour)
        assertEquals(24, greetings.size)
        assertEquals(emptyList<String>(), greetings.filter { it.isBlank() })
    }

    @Test fun greetingMatchesTimeOfDayBoundaries() {
        assertEquals("Good night", greetingForHour(0))
        assertEquals("Good night", greetingForHour(4))
        assertEquals("Good morning", greetingForHour(5))
        assertEquals("Good morning", greetingForHour(11))
        assertEquals("Good afternoon", greetingForHour(12))
        assertEquals("Good afternoon", greetingForHour(17))
        assertEquals("Good evening", greetingForHour(18))
        assertEquals("Good evening", greetingForHour(23))
    }
}
