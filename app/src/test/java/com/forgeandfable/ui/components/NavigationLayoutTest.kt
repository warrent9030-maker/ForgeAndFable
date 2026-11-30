package com.forgeandfable.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationLayoutTest {
    @Test
    fun phonesKeepTheBottomBar() {
        assertFalse(NavigationLayout.useRail(411))
        assertFalse(NavigationLayout.useRail(599))
    }

    @Test
    fun wideWindowsUseTheRail() {
        assertTrue(NavigationLayout.useRail(600))
        assertTrue(NavigationLayout.useRail(840))
    }

    @Test
    fun everyBottomDestinationHasARoute() {
        assertTrue(BottomNavDestination.entries.all { it.route.isNotBlank() })
    }
}
