package com.forgeandfable.ui.screens.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DebridDownloadProviderSelectionTest {

    @Test
    fun toggleTorBoxOnDisablesRealDebrid() {
        assertEquals(
            true to false,
            DebridDownloadProviderSelection.toggleTorBox(
                enabled = true,
                currentRealDebridEnabled = true,
            ),
        )
    }

    @Test
    fun toggleRealDebridOnDisablesTorBox() {
        assertEquals(
            false to true,
            DebridDownloadProviderSelection.toggleRealDebrid(
                enabled = true,
                currentTorBoxEnabled = true,
            ),
        )
    }

    @Test
    fun normalizeBothEnabledKeepsTorBox() {
        assertEquals(
            true to false,
            DebridDownloadProviderSelection.normalize(
                torBoxEnabled = true,
                realDebridEnabled = true,
            ),
        )
    }
}
