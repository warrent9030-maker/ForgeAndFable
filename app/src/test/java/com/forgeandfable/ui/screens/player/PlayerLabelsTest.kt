package com.forgeandfable.ui.screens.player

import com.forgeandfable.domain.player.PlaybackState
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerLabelsTest {

    @Test
    fun sleepChipReadsSleepWhenTimerIsOff() {
        assertEquals("Sleep", sleepTimerChipLabel(PlaybackState()))
    }

    @Test
    fun sleepChipShowsRemainingMinutes() {
        assertEquals(
            "25m",
            sleepTimerChipLabel(PlaybackState(sleepTimerRemainingMs = 24 * 60_000L + 1L)),
        )
    }

    @Test
    fun sleepChipShowsEndOfChapterAndFadingStates() {
        assertEquals(
            "End of chapter",
            sleepTimerChipLabel(PlaybackState(sleepTimerIsEndOfChapter = true)),
        )
        assertEquals(
            "Fading",
            sleepTimerChipLabel(
                PlaybackState(sleepTimerIsFading = true, sleepTimerRemainingMs = 3_000L),
            ),
        )
    }

    @Test
    fun chapterCountLabelIsSingularForOneChapter() {
        assertEquals("1 chapter", chapterCountLabel(1))
        assertEquals("12 chapters", chapterCountLabel(12))
        assertEquals("0 chapters", chapterCountLabel(0))
    }

    @Test
    fun ringUsesPositionOverDurationWhenDurationIsKnown() {
        val fraction = bookProgressFraction(
            PlaybackState(positionMs = 90_000L, durationMs = 360_000L, progressFraction = 0f),
        )
        assertEquals(0.25f, fraction, 0.001f)
    }

    @Test
    fun ringFallsBackToReportedFractionWhenDurationIsUnknown() {
        val fraction = bookProgressFraction(
            PlaybackState(positionMs = 90_000L, durationMs = 0L, progressFraction = 0.4f),
        )
        assertEquals(0.4f, fraction, 0.001f)
    }
}
