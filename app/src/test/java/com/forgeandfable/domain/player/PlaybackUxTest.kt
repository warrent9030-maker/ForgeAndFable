package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackUxTest {

    @Test
    fun nextSpeedCyclesThroughAudiobookSpeeds() {
        assertEquals(1.25f, PlaybackUx.nextSpeed(1.0f), 0.001f)
        assertEquals(0.75f, PlaybackUx.nextSpeed(2.0f), 0.001f)
    }

    @Test
    fun closestSpeedSelectsNearestAllowedSpeed() {
        assertEquals(1.25f, PlaybackUx.closestSpeed(1.3f), 0.001f)
        assertEquals(2.0f, PlaybackUx.closestSpeed(4.0f), 0.001f)
    }

    @Test
    fun sleepTimerStatusFormatsOffAndRemainingTime() {
        assertEquals("Off", PlaybackUx.sleepTimerStatus(null))
        assertEquals("Stops in 15m", PlaybackUx.sleepTimerStatus(14 * 60_000L + 1L))
        assertEquals("Stopping", PlaybackUx.sleepTimerStatus(0L))
    }

    @Test
    fun remainingTimerMsNeverReturnsNegative() {
        assertEquals(60_000L, PlaybackUx.remainingTimerMs(160_000L, 100_000L))
        assertEquals(0L, PlaybackUx.remainingTimerMs(100_000L, 160_000L))
    }

    @Test
    fun displayChapterTitleCleansBlankAndGenericTitles() {
        assertEquals("Chapter 3", PlaybackUx.displayChapterTitle(PlayerChapter("", 0L), 2))
        assertEquals("Chapter 4", PlaybackUx.displayChapterTitle(PlayerChapter("12", 0L), 3))
        assertEquals("Chapter 5", PlaybackUx.displayChapterTitle(PlayerChapter("Chapter 12", 0L), 4))
        assertEquals("The Open Door", PlaybackUx.displayChapterTitle(PlayerChapter(" The Open Door ", 0L), 0))
    }

    @Test
    fun chapterSubtitleUsesNextChapterWhenEndIsMissing() {
        val chapter = PlayerChapter("Opening", startMs = 65_000L)
        val nextChapter = PlayerChapter("Second", startMs = 125_000L)

        assertEquals("1:05 - 2:05", PlaybackUx.chapterSubtitle(chapter, nextChapter, durationMs = 0L))
    }
}
