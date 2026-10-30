package com.forgeandfable.ui.screens.player

import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Lens ux-2026-10-30-1: only an option that is on looks selected, and an on toggle shows a check. */
@RunWith(AndroidJUnit4::class)
class PlayerChipTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun skipSilenceShowsACheckOnlyWhenOnAndKeepsItsSpokenState() {
        var on by mutableStateOf(false)
        var fontScale by mutableStateOf(1f)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                Row {
                    PlayerChip(
                        label = "Skip silence",
                        icon = Icons.Filled.GraphicEq,
                        selected = on,
                        checked = on,
                        accessibilityLabel = "Skip silence, ${if (on) "on" else "off"}",
                        onClick = { on = !on },
                    )
                    // Note is an action: never selected, never checked.
                    PlayerChip(label = "Note", selected = false, accessibilityLabel = "Add a note", onClick = {})
                }
            }
        }

        listOf(1f, 1.3f).forEach { scale ->
            fontScale = scale
            on = false
            composeRule.onAllNodesWithTag(PlayerChipCheckTag, useUnmergedTree = true).assertCountEquals(0)
            composeRule.onNodeWithContentDescription("Skip silence, off").assertHeightIsAtLeast(48.dp)

            on = true
            composeRule.onAllNodesWithTag(PlayerChipCheckTag, useUnmergedTree = true).assertCountEquals(1)
            composeRule.onNodeWithContentDescription("Skip silence, on").assertHeightIsAtLeast(48.dp)
            composeRule.onNodeWithContentDescription("Add a note").assertHeightIsAtLeast(48.dp)
        }
    }
}
