package com.forgeandfable.ui.screens.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DetailSecondaryActionsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun bothActionsShareOneRowAtLargeFontOnAPhoneWidth() {
        var removed = 0
        var toggled = 0
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                // A 411dp-wide phone less the detail page's 20dp side padding.
                Box(Modifier.width(371.dp)) {
                    DetailSecondaryActions(
                        showPlayNext = true,
                        isPlayNextPick = true,
                        removableDownloadBytes = 85_700_000L,
                        isRemovingDownload = false,
                        onTogglePlayNext = { toggled++ },
                        onRemoveDownload = { removed++ },
                    )
                }
            }
        }

        val playNext = composeRule.onNodeWithContentDescription("Remove from Play next")
        val remove = composeRule.onNodeWithContentDescription("Remove download", substring = true)
        val playBounds = playNext.getUnclippedBoundsInRoot()
        val removeBounds = remove.getUnclippedBoundsInRoot()

        assertEquals("one row: play ${playBounds.width} remove ${removeBounds.width}", playBounds.top, removeBounds.top)
        // Visible buttons are ~43dp here; Compose pads the touch target to 48dp.
        playNext.assertTouchHeightIsEqualTo(48.dp)
        remove.assertTouchHeightIsEqualTo(48.dp)

        playNext.performClick()
        remove.performClick()
        assertEquals(1, toggled)
        assertEquals(1, removed)
    }
}
