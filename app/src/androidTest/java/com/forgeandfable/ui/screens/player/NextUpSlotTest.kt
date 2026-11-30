package com.forgeandfable.ui.screens.player

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.domain.player.UpNextCountdown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.text.TextLayoutResult
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NextUpSlotTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val longTitle = "Through the Looking-Glass, and What Alice Found There — Unabridged Edition"
    private val pick = NextUpPreview(longTitle, isPick = true)
    private val series = NextUpPreview(longTitle, isPick = false)
    private val countdown = UpNextCountdown(itemId = 7L, title = longTitle, secondsLeft = 5)

    @Test
    fun countdownTakesTheSameHeightAsTheNextRowAtEveryFontScale() {
        var fontScale by mutableStateOf(1f)
        var preview by mutableStateOf<NextUpPreview?>(pick)
        var upNext by mutableStateOf<UpNextCountdown?>(null)
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                NextUpSlot(preview, upNext, onClearPick = {}, onCancelUpNext = {}, onPlayUpNextNow = {})
            }
        }

        // Before the end (pick or series), then during the countdown.
        listOf(1f, 1.3f).forEach { scale ->
            fontScale = scale
            listOf<Pair<NextUpPreview?, UpNextCountdown?>>(pick to null, series to null, pick to countdown)
                .forEach { (p, u) ->
                    preview = p
                    upNext = u
                    composeRule.waitForIdle()
                    assertEquals("scale $scale, upNext=${u != null}, pick=${p?.isPick}", NextUpSlotHeight, slotHeight())
                }
        }
    }

    @Test
    fun cancelAndPlayNowStillWorkAtLargeFontScale() {
        var cancelled = 0
        var playedNow = 0
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                NextUpSlot(
                    nextUp = pick,
                    upNext = countdown,
                    onClearPick = {},
                    onCancelUpNext = { cancelled++ },
                    onPlayUpNextNow = { playedNow++ },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Cancel Up next").assertTouchHeightIsEqualTo(48.dp).performClick()
        composeRule.onNodeWithContentDescription("Play $longTitle now").assertTouchHeightIsEqualTo(48.dp).performClick()

        assertEquals(1, cancelled)
        assertEquals(1, playedNow)
    }

    @Test
    fun theCountdownShowsTheStartOfTheTitleAtLargeFontScaleOnA411dpPhone() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.3f)) {
                Box(Modifier.width(411.dp).padding(horizontal = 20.dp)) {
                    NextUpSlot(nextUp = pick, upNext = countdown, onClearPick = {}, onCancelUpNext = {}, onPlayUpNextNow = {})
                }
            }
        }

        val label = composeRule.onNodeWithText("Up next in 5s", substring = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        label.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        val visible = layouts.single().let { it.layoutInput.text.text.substring(0, it.getLineEnd(0, visibleEnd = true)) }
        // Lens asked for at least "Alice's Adventures…"; this title's start is as long.
        assertTrue(visible, visible.startsWith("Up next in 5s: Through the Look"))
    }

    @Test
    fun clearSaysItClearsThePlayNextPickForThatBook() {
        var cleared = 0
        composeRule.setContent {
            NextUpSlot(nextUp = pick, upNext = null, onClearPick = { cleared++ }, onCancelUpNext = {}, onPlayUpNextNow = {})
        }

        composeRule.onNodeWithContentDescription("Clear Play next: $longTitle").performClick()

        assertEquals(1, cleared)
    }

    private fun slotHeight(): Dp = composeRule.onNodeWithTag(NextUpSlotTag).getUnclippedBoundsInRoot().height
}
