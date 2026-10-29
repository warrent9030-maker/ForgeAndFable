package com.forgeandfable.ui.screens.reader

import android.view.KeyEvent
import com.forgeandfable.ui.screens.reader.ReaderScrollTurn.ChapterEdge
import com.forgeandfable.ui.screens.reader.ReaderScrollTurn.ScrollTo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** idea-2026-10-29-1: tap the edges or press a volume key to turn pages. */
class ReaderPageTurnsTest {
    @After
    fun releaseKeys() {
        ReaderVolumeKeys.handler = null
    }

    // ── Edge zones ─────────────────────────────────────────────

    @Test
    fun outerQuartersTurnAndTheMiddleTogglesTheChrome() {
        assertEquals(ReaderTapAction.BACK, ReaderPageTurns.tapAction(0.0, tapToTurn = true))
        assertEquals(ReaderTapAction.BACK, ReaderPageTurns.tapAction(0.24, tapToTurn = true))
        assertEquals(ReaderTapAction.TOGGLE_CHROME, ReaderPageTurns.tapAction(0.25, tapToTurn = true))
        assertEquals(ReaderTapAction.TOGGLE_CHROME, ReaderPageTurns.tapAction(0.5, tapToTurn = true))
        assertEquals(ReaderTapAction.TOGGLE_CHROME, ReaderPageTurns.tapAction(0.75, tapToTurn = true))
        assertEquals(ReaderTapAction.FORWARD, ReaderPageTurns.tapAction(0.76, tapToTurn = true))
        assertEquals(ReaderTapAction.FORWARD, ReaderPageTurns.tapAction(1.0, tapToTurn = true))
    }

    @Test
    fun withTheSettingOffEveryTapTogglesTheChrome() {
        listOf(0.0, 0.5, 1.0).forEach { x ->
            assertEquals(ReaderTapAction.TOGGLE_CHROME, ReaderPageTurns.tapAction(x, tapToTurn = false))
        }
        assertEquals(ReaderTapAction.TOGGLE_CHROME, ReaderPageTurns.tapAction(Double.NaN, tapToTurn = true))
    }

    @Test
    fun rightToLeftBooksTurnForwardFromTheLeftEdge() {
        assertEquals(ReaderTapAction.FORWARD, ReaderPageTurns.tapAction(0.1, tapToTurn = true, rtl = true))
        assertEquals(ReaderTapAction.BACK, ReaderPageTurns.tapAction(0.9, tapToTurn = true, rtl = true))
    }

    // ── Scrolling one screen ───────────────────────────────────

    @Test
    fun aTurnMovesOneScreenLessTheOverlap() {
        // 1000px screen: 900px per turn, so the last 100px stay in view.
        assertEquals(ScrollTo(1_900), ReaderPageTurns.scrollTurn(1_000, maxScroll = 5_000, viewportHeight = 1_000, forward = true))
        assertEquals(ScrollTo(100), ReaderPageTurns.scrollTurn(1_000, maxScroll = 5_000, viewportHeight = 1_000, forward = false))
    }

    @Test
    fun theLastAndFirstScreenStopAtTheChapterEdgeRatherThanSkipping() {
        assertEquals(ScrollTo(5_000), ReaderPageTurns.scrollTurn(4_500, maxScroll = 5_000, viewportHeight = 1_000, forward = true))
        assertEquals(ScrollTo(0), ReaderPageTurns.scrollTurn(400, maxScroll = 5_000, viewportHeight = 1_000, forward = false))
    }

    @Test
    fun atTheEndOrStartTheTurnCrossesIntoTheNextOrPreviousChapter() {
        assertEquals(ChapterEdge, ReaderPageTurns.scrollTurn(5_000, maxScroll = 5_000, viewportHeight = 1_000, forward = true))
        assertEquals(ChapterEdge, ReaderPageTurns.scrollTurn(4_999, maxScroll = 5_000, viewportHeight = 1_000, forward = true))
        assertEquals(ChapterEdge, ReaderPageTurns.scrollTurn(0, maxScroll = 5_000, viewportHeight = 1_000, forward = false))
        // A chapter that fits on one screen is at both edges.
        assertEquals(ChapterEdge, ReaderPageTurns.scrollTurn(0, maxScroll = 0, viewportHeight = 1_000, forward = true))
        assertEquals(ChapterEdge, ReaderPageTurns.scrollTurn(0, maxScroll = 0, viewportHeight = 1_000, forward = false))
    }

    // ── Volume keys ────────────────────────────────────────────

    @Test
    fun volumeDownIsForwardAndUpIsBack() {
        assertEquals(true, ReaderPageTurns.volumeKeyDirection(KeyEvent.KEYCODE_VOLUME_DOWN))
        assertEquals(false, ReaderPageTurns.volumeKeyDirection(KeyEvent.KEYCODE_VOLUME_UP))
        assertNull(ReaderPageTurns.volumeKeyDirection(KeyEvent.KEYCODE_VOLUME_MUTE))
    }

    @Test
    fun volumeKeysTurnOnlyWhenOnAndNothingIsPlaying() {
        assertTrue(ReaderPageTurns.volumeKeysTurnPages(settingOn = true, readAloudPlaying = false, audiobookPlaying = false))
        assertFalse(ReaderPageTurns.volumeKeysTurnPages(settingOn = false, readAloudPlaying = false, audiobookPlaying = false))
        assertFalse(ReaderPageTurns.volumeKeysTurnPages(settingOn = true, readAloudPlaying = true, audiobookPlaying = false))
        assertFalse(ReaderPageTurns.volumeKeysTurnPages(settingOn = true, readAloudPlaying = false, audiobookPlaying = true))
    }

    @Test
    fun anActiveReaderTakesThePressAndReleaseAndTurnsOncePerPress() {
        val turns = mutableListOf<Boolean>()
        ReaderVolumeKeys.handler = handler(active = true, turns)

        assertTrue(ReaderVolumeKeys.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertTrue(ReaderVolumeKeys.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 3))
        assertTrue(ReaderVolumeKeys.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_UP, repeatCount = 0))
        assertTrue(ReaderVolumeKeys.dispatch(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN, repeatCount = 0))

        assertEquals(listOf(true, false), turns)
    }

    @Test
    fun withNoReaderOrAnInactiveOneTheVolumeKeysAreLeftAlone() {
        assertFalse(ReaderVolumeKeys.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 0))

        val turns = mutableListOf<Boolean>()
        ReaderVolumeKeys.handler = handler(active = false, turns)
        assertFalse(ReaderVolumeKeys.dispatch(KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertFalse(ReaderVolumeKeys.dispatch(KeyEvent.KEYCODE_BACK, KeyEvent.ACTION_DOWN, repeatCount = 0))
        assertTrue(turns.isEmpty())
    }

    private fun handler(active: Boolean, turns: MutableList<Boolean>) = object : ReaderVolumeKeys.Handler {
        override fun active() = active
        override fun turn(forward: Boolean) {
            turns += forward
        }
    }
}
