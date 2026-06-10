package com.forgeandfable.ui.screens.stats

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StatsCalculatorTest {

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 5, 21)

    @Test
    fun emptyLibraryReturnsZeroStatsAndEmptyChartBars() {
        val stats = calculate(emptyList())

        assertEquals(0, stats.currentStreakDays)
        assertEquals(0L, stats.weeklyListeningMs)
        assertEquals(0, stats.weeklyPagesRead)
        assertEquals(0, stats.librarySize)
        assertEquals(7, stats.chartDays.size)
        assertEquals(List(7) { 0f }, stats.chartDays.map { it.normalizedValue })
    }

    @Test
    fun weeklyAudiobookTimeUsesPositionMsThenProgressFallback() {
        val stats = calculate(
            listOf(
                audiobook(
                    durationMs = hours(10),
                    progress = progress(positionMs = hours(2), updatedOn = today),
                ),
                audiobook(
                    durationMs = hours(8),
                    progress = progress(progress = 0.25, updatedOn = today.minusDays(2)),
                ),
                audiobook(
                    durationMs = hours(20),
                    progress = progress(positionMs = hours(5), updatedOn = today.minusDays(8)),
                ),
            ),
        )

        assertEquals(hours(4), stats.weeklyListeningMs)
    }

    @Test
    fun weeklyEbookPagesUsesCurrentPageThenProgressFallback() {
        val stats = calculate(
            listOf(
                ebook(
                    pageCount = 300,
                    progress = progress(currentPage = 80, updatedOn = today),
                ),
                ebook(
                    pageCount = 400,
                    progress = progress(progress = 0.5, updatedOn = today.minusDays(3)),
                ),
                ebook(
                    pageCount = 900,
                    progress = progress(currentPage = 100, updatedOn = today.minusDays(9)),
                ),
            ),
        )

        assertEquals(280, stats.weeklyPagesRead)
    }

    @Test
    fun dailyAggregatesIncludeOnlyTodayActivity() {
        val stats = calculate(
            listOf(
                ebook(
                    pageCount = 300,
                    progress = progress(currentPage = 42, updatedOn = today),
                ),
                ebook(
                    pageCount = 400,
                    progress = progress(currentPage = 120, updatedOn = today.minusDays(1)),
                ),
                audiobook(
                    durationMs = hours(3),
                    progress = progress(positionMs = hours(1), updatedOn = today),
                ),
                audiobook(
                    durationMs = hours(5),
                    progress = progress(positionMs = hours(2), updatedOn = today.minusDays(2)),
                ),
            ),
        )

        assertEquals(42, stats.dailyPagesRead)
        assertEquals(hours(1), stats.dailyListeningMs)
    }

    @Test
    fun dailyAndWeeklyAggregatesDoNotInterfere() {
        val stats = calculate(
            listOf(
                ebook(progress = progress(currentPage = 25, updatedOn = today)),
                ebook(progress = progress(currentPage = 40, updatedOn = today.minusDays(6))),
                ebook(progress = progress(currentPage = 80, updatedOn = today.minusDays(7))),
                audiobook(progress = progress(positionMs = hours(1), updatedOn = today)),
                audiobook(progress = progress(positionMs = hours(2), updatedOn = today.minusDays(6))),
                audiobook(progress = progress(positionMs = hours(4), updatedOn = today.minusDays(7))),
            ),
        )

        assertEquals(25, stats.dailyPagesRead)
        assertEquals(hours(1), stats.dailyListeningMs)
        assertEquals(65, stats.weeklyPagesRead)
        assertEquals(hours(3), stats.weeklyListeningMs)
    }

    @Test
    fun streakCountsFromTodayAcrossConsecutiveActivityDays() {
        val stats = calculate(
            listOf(
                ebook(progress = progress(currentPage = 10, updatedOn = today)),
                ebook(progress = progress(currentPage = 20, updatedOn = today.minusDays(1))),
                ebook(progress = progress(currentPage = 30, updatedOn = today.minusDays(2))),
                ebook(progress = progress(currentPage = 40, updatedOn = today.minusDays(4))),
            ),
        )

        assertEquals(3, stats.currentStreakDays)
    }

    @Test
    fun streakIsKeptWhenYesterdayWasActiveAndTodayWasNot() {
        val stats = calculate(
            listOf(
                ebook(progress = progress(currentPage = 20, updatedOn = today.minusDays(1))),
                ebook(progress = progress(currentPage = 30, updatedOn = today.minusDays(2))),
            ),
        )

        assertEquals(2, stats.currentStreakDays)
    }

    @Test
    fun streakIsZeroWhenTodayAndYesterdayHaveNoActivity() {
        val stats = calculate(
            listOf(
                ebook(progress = progress(currentPage = 20, updatedOn = today.minusDays(2))),
                ebook(openedOn = null, progress = null),
            ),
        )

        assertEquals(0, stats.currentStreakDays)
    }

    @Test
    fun totalsIncludeCompletedInProgressAndLibrarySize() {
        val stats = calculate(
            listOf(
                ebook(isFinished = true, progress = progress(isCompleted = true, updatedOn = today)),
                audiobook(progress = progress(positionMs = hours(1), updatedOn = today)),
                ebook(progress = progress(currentPage = 50, updatedOn = today.minusDays(1))),
                ebook(progress = null),
            ),
        )

        assertEquals(4, stats.librarySize)
        assertEquals(1, stats.completedCount)
        assertEquals(2, stats.inProgressCount)
        assertEquals(2, stats.activeDays)
    }

    @Test
    fun chartNormalizesLastSevenDaysOldestToNewest() {
        val stats = calculate(
            listOf(
                ebook(progress = progress(currentPage = 50, updatedOn = today.minusDays(6))),
                ebook(progress = progress(currentPage = 100, updatedOn = today.minusDays(3))),
                audiobook(progress = progress(positionMs = hours(2), updatedOn = today)),
            ),
        )

        assertEquals(today.minusDays(6), stats.chartDays.first().date)
        assertEquals(today, stats.chartDays.last().date)
        assertEquals(0.5f, stats.chartDays[0].normalizedValue, 0.0001f)
        assertEquals(1.0f, stats.chartDays[3].normalizedValue, 0.0001f)
        assertEquals(0.02f, stats.chartDays[6].normalizedValue, 0.0001f)
    }

    private fun calculate(items: List<LibraryWithProgress>): StatsSummary =
        StatsCalculator.calculate(items = items, today = today, zoneId = zone)

    private fun ebook(
        pageCount: Int = 100,
        openedOn: LocalDate? = null,
        isFinished: Boolean = false,
        progress: ProgressEntity? = null,
    ): LibraryWithProgress =
        item(
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            pageCount = pageCount,
            openedOn = openedOn,
            isFinished = isFinished,
            progress = progress,
        )

    private fun audiobook(
        durationMs: Long = hours(1),
        openedOn: LocalDate? = null,
        isFinished: Boolean = false,
        progress: ProgressEntity? = null,
    ): LibraryWithProgress =
        item(
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            durationMs = durationMs,
            openedOn = openedOn,
            isFinished = isFinished,
            progress = progress,
        )

    private fun item(
        mediaType: MediaType,
        format: MediaFormat,
        durationMs: Long = 0L,
        pageCount: Int = 0,
        openedOn: LocalDate? = null,
        isFinished: Boolean = false,
        progress: ProgressEntity? = null,
    ): LibraryWithProgress =
        LibraryWithProgress(
            item = LibraryItemEntity(
                id = nextId++,
                title = "Title $nextId",
                author = "Author",
                mediaType = mediaType,
                format = format,
                source = ContentSource.LOCAL,
                durationMs = durationMs,
                pageCount = pageCount,
                lastOpenedAt = openedOn?.millis(),
                isFinished = isFinished,
            ),
            progress = progress?.copy(libraryItemId = nextId - 1),
        )

    private fun progress(
        progress: Double = 0.0,
        currentPage: Int = 0,
        positionMs: Long = 0L,
        updatedOn: LocalDate = today,
        isCompleted: Boolean = false,
    ): ProgressEntity =
        ProgressEntity(
            libraryItemId = 0L,
            progress = progress,
            currentPage = currentPage,
            positionMs = positionMs,
            lastUpdatedAt = updatedOn.millis(),
            isCompleted = isCompleted,
        )

    private fun LocalDate.millis(): Long =
        atStartOfDay(zone).toInstant().toEpochMilli()

    private companion object {
        var nextId = 1L

        fun hours(value: Int): Long = value * 3_600_000L
    }
}
