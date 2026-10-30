package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackUxTest {

    @Test
    fun nextSpeedCyclesThroughAudiobookSpeeds() {
        assertEquals(1.1f, PlaybackUx.nextSpeed(1.0f), 0.001f)
        assertEquals(2.1f, PlaybackUx.nextSpeed(2.0f), 0.001f)
    }

    @Test
    fun closestSpeedSelectsNearestAllowedSpeed() {
        assertEquals(1.3f, PlaybackUx.closestSpeed(1.3f), 0.001f)
        assertEquals(3.0f, PlaybackUx.closestSpeed(4.0f), 0.001f)
    }

    @Test
    fun sleepTimerStatusFormatsOffAndRemainingTime() {
        assertEquals("Off", PlaybackUx.sleepTimerStatus(null))
        assertEquals("Stops in 15m", PlaybackUx.sleepTimerStatus(14 * 60_000L + 1L))
        assertEquals("Stopping", PlaybackUx.sleepTimerStatus(0L))
    }

    @Test
    fun sleepTimerStatusShowsEndOfChapterWhenActive() {
        assertEquals(
            "Stops after chapter",
            PlaybackUx.sleepTimerStatus(
                PlaybackState(
                    sleepTimerIsEndOfChapter = true,
                    sleepTimerChapterTargetIndex = 2,
                    sleepTimerRemainingMs = 15_000L,
                ),
            ),
        )
    }

    @Test
    fun sleepTimerStatusUsesFixedTimerWhenEndOfChapterInactive() {
        assertEquals(
            "Stops in 1m",
            PlaybackUx.sleepTimerStatus(
                PlaybackState(
                    sleepTimerIsEndOfChapter = false,
                    sleepTimerRemainingMs = 1L,
                ),
            ),
        )
    }

    @Test
    fun sleepTimerStatusShowsFadingOutWhenFading() {
        assertEquals(
            "Fading out\u2026",
            PlaybackUx.sleepTimerStatus(
                PlaybackState(sleepTimerIsFading = true),
            ),
        )
    }

    @Test
    fun remainingTimerMsNeverReturnsNegative() {
        assertEquals(60_000L, PlaybackUx.remainingTimerMs(160_000L, 100_000L))
        assertEquals(0L, PlaybackUx.remainingTimerMs(100_000L, 160_000L))
    }

    @Test
    fun displayChapterTitleCleansBlankAndGenericTitles() {
        assertEquals("Chapter 3", PlaybackUx.displayChapterTitle(PlayerChapter("", 0L), 2))
        assertEquals("Chapter 2", PlaybackUx.displayChapterTitle(PlayerChapter("002", 0L), 1))
        assertEquals("Chapter 4", PlaybackUx.displayChapterTitle(PlayerChapter("12", 0L), 3))
        assertEquals("Chapter 5", PlaybackUx.displayChapterTitle(PlayerChapter("Chapter 12", 0L), 4))
        assertEquals("The Open Door", PlaybackUx.displayChapterTitle(PlayerChapter(" The Open Door ", 0L), 0))
    }

    @Test
    fun displayCurrentChapterLabelCleansGenericCurrentChapterTitles() {
        val state = PlaybackState(
            currentChapter = "002",
            chapters = listOf(
                PlayerChapter("001", 0L),
                PlayerChapter("002", 60_000L),
            ),
            currentChapterIndex = 1,
            hasChapters = true,
        )

        assertEquals("Chapter 2", PlaybackUx.displayCurrentChapterLabel(state))
    }

    @Test
    fun displayCurrentChapterLabelUsesGenericNumberWhenIndexIsMissing() {
        assertEquals(
            "Chapter 2",
            PlaybackUx.displayCurrentChapterLabel(
                currentChapter = "002",
                chapters = emptyList(),
                currentChapterIndex = -1,
            ),
        )
    }

    @Test
    fun displayCurrentChapterLabelPreservesRealChapterTitles() {
        val state = PlaybackState(
            currentChapter = "A Thousand Miles Up",
            chapters = listOf(PlayerChapter("A Thousand Miles Up", 0L)),
            currentChapterIndex = 0,
            hasChapters = true,
        )

        assertEquals("A Thousand Miles Up", PlaybackUx.displayCurrentChapterLabel(state))
    }

    @Test
    fun chapterSubtitleUsesNextChapterWhenEndIsMissing() {
        val chapter = PlayerChapter("Opening", startMs = 65_000L)
        val nextChapter = PlayerChapter("Second", startMs = 125_000L)

        assertEquals("1:05 - 2:05", PlaybackUx.chapterSubtitle(chapter, nextChapter, durationMs = 0L))
    }

    @Test
    fun progressMetricsFallsBackToWholeBookWithoutChapters() {
        val metrics = PlaybackUx.progressMetrics(
            positionMs = 30_000L,
            durationMs = 120_000L,
            chapters = emptyList(),
            currentChapterIndex = -1,
        )

        assertEquals(false, metrics.isChapterRelative)
        assertEquals(30_000L, metrics.chapterPositionMs)
        assertEquals(120_000L, metrics.chapterDurationMs)
        assertEquals(0.25f, metrics.chapterProgressFraction, 0.001f)
        assertEquals(90_000L, metrics.bookRemainingMs)
    }

    @Test
    fun progressMetricsUsesCurrentChapterSpanWhenEndExists() {
        val metrics = PlaybackUx.progressMetrics(
            positionMs = 150_000L,
            durationMs = 400_000L,
            chapters = listOf(
                PlayerChapter("One", startMs = 0L, endMs = 100_000L),
                PlayerChapter("Two", startMs = 100_000L, endMs = 200_000L),
            ),
            currentChapterIndex = 1,
        )

        assertEquals(true, metrics.isChapterRelative)
        assertEquals(100_000L, metrics.currentChapterStartMs)
        assertEquals(200_000L, metrics.currentChapterEndMs)
        assertEquals(50_000L, metrics.chapterPositionMs)
        assertEquals(100_000L, metrics.chapterDurationMs)
        assertEquals(0.5f, metrics.chapterProgressFraction, 0.001f)
        assertEquals(250_000L, metrics.bookRemainingMs)
    }

    @Test
    fun progressMetricsUsesNextChapterStartWhenEndIsMissing() {
        val metrics = PlaybackUx.progressMetrics(
            positionMs = 125_000L,
            durationMs = 400_000L,
            chapters = listOf(
                PlayerChapter("One", startMs = 0L),
                PlayerChapter("Two", startMs = 100_000L),
                PlayerChapter("Three", startMs = 200_000L),
            ),
            currentChapterIndex = 1,
        )

        assertEquals(true, metrics.isChapterRelative)
        assertEquals(100_000L, metrics.currentChapterStartMs)
        assertEquals(200_000L, metrics.currentChapterEndMs)
        assertEquals(25_000L, metrics.chapterPositionMs)
        assertEquals(0.25f, metrics.chapterProgressFraction, 0.001f)
    }

    @Test
    fun progressMetricsUsesBookDurationForLastChapterWithoutEnd() {
        val metrics = PlaybackUx.progressMetrics(
            positionMs = 350_000L,
            durationMs = 400_000L,
            chapters = listOf(
                PlayerChapter("One", startMs = 0L),
                PlayerChapter("Two", startMs = 300_000L),
            ),
            currentChapterIndex = 1,
        )

        assertEquals(true, metrics.isChapterRelative)
        assertEquals(300_000L, metrics.currentChapterStartMs)
        assertEquals(400_000L, metrics.currentChapterEndMs)
        assertEquals(50_000L, metrics.chapterPositionMs)
        assertEquals(100_000L, metrics.chapterDurationMs)
    }

    @Test
    fun progressMetricsClampsPositionsOutsideChapterBounds() {
        val beforeChapter = PlaybackUx.progressMetrics(
            positionMs = 50_000L,
            durationMs = 400_000L,
            chapters = listOf(PlayerChapter("Two", startMs = 100_000L, endMs = 200_000L)),
            currentChapterIndex = 0,
        )
        val afterChapter = PlaybackUx.progressMetrics(
            positionMs = 250_000L,
            durationMs = 400_000L,
            chapters = listOf(PlayerChapter("Two", startMs = 100_000L, endMs = 200_000L)),
            currentChapterIndex = 0,
        )

        assertEquals(0L, beforeChapter.chapterPositionMs)
        assertEquals(0f, beforeChapter.chapterProgressFraction, 0.001f)
        assertEquals(100_000L, afterChapter.chapterPositionMs)
        assertEquals(1f, afterChapter.chapterProgressFraction, 0.001f)
    }

    @Test
    fun progressMetricsFallsBackForInvalidChapterIndexOrSpan() {
        val invalidIndex = PlaybackUx.progressMetrics(
            positionMs = 50_000L,
            durationMs = 100_000L,
            chapters = listOf(PlayerChapter("One", startMs = 0L)),
            currentChapterIndex = 4,
        )
        val invalidSpan = PlaybackUx.progressMetrics(
            positionMs = 50_000L,
            durationMs = 70_000L,
            chapters = listOf(PlayerChapter("One", startMs = 80_000L, endMs = 70_000L)),
            currentChapterIndex = 0,
        )

        assertEquals(false, invalidIndex.isChapterRelative)
        assertEquals(0.5f, invalidIndex.chapterProgressFraction, 0.001f)
        assertEquals(false, invalidSpan.isChapterRelative)
        assertEquals(50_000L, invalidSpan.chapterPositionMs)
        assertEquals(70_000L, invalidSpan.chapterDurationMs)
    }

    @Test
    fun scrubPositionMapsFractionInsideCurrentChapterToBookPosition() {
        val metrics = PlaybackUx.progressMetrics(
            positionMs = 125_000L,
            durationMs = 400_000L,
            chapters = listOf(
                PlayerChapter("One", startMs = 0L),
                PlayerChapter("Two", startMs = 100_000L),
                PlayerChapter("Three", startMs = 200_000L),
            ),
            currentChapterIndex = 1,
        )

        assertEquals(150_000L, PlaybackUx.scrubPositionMs(metrics, 0.5f))
    }

    @Test
    fun scrubPositionClampsOutsideFractionsToCurrentChapterBounds() {
        val metrics = PlaybackUx.progressMetrics(
            positionMs = 125_000L,
            durationMs = 400_000L,
            chapters = listOf(
                PlayerChapter("One", startMs = 0L),
                PlayerChapter("Two", startMs = 100_000L, endMs = 200_000L),
            ),
            currentChapterIndex = 1,
        )

        assertEquals(100_000L, PlaybackUx.scrubPositionMs(metrics, -0.5f))
        assertEquals(200_000L, PlaybackUx.scrubPositionMs(metrics, 1.5f))
    }

    @Test
    fun scrubPositionFallsBackAcrossWholeBookWithoutChapters() {
        val metrics = PlaybackUx.progressMetrics(
            positionMs = 30_000L,
            durationMs = 120_000L,
            chapters = emptyList(),
            currentChapterIndex = -1,
        )

        assertEquals(90_000L, PlaybackUx.scrubPositionMs(metrics, 0.75f))
    }

    @Test
    fun `only a speed other than normal counts as a custom speed`() {
        assertEquals(false, PlaybackUx.isCustomSpeed(1f))
        assertEquals(false, PlaybackUx.isCustomSpeed(1.0001f))
        assertEquals(true, PlaybackUx.isCustomSpeed(1.5f))
        assertEquals(true, PlaybackUx.isCustomSpeed(0.75f))
    }
}
