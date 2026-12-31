package com.forgeandfable.ui.screens.stats

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ListeningSessionEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class StatsCalculatorTest {

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 5, 21)

    @Test
    fun emptyLibraryReturnsZeroStatsAndEmptyChartBars() {
        val stats = calculate(emptyList())

        assertEquals(0, stats.currentStreakDays)
        assertEquals(0, stats.longestStreakDays)
        assertEquals(0L, stats.totalListeningMs)
        assertEquals(0, stats.totalPagesRead)
        assertEquals(0, stats.activeDays)
        assertEquals(-1, stats.peakListeningHour)
        assertEquals(0L, stats.weeklyListeningMs)
        assertEquals(0, stats.weeklyPagesRead)
        assertEquals(0, stats.librarySize)
        assertEquals(7, stats.chartDays.size)
        assertEquals(List(7) { 0f }, stats.chartDays.map { it.normalizedValue })
    }

    @Test
    fun minutesRoundedUpRoundsPositiveDurationsUp() {
        assertEquals(0, (-1L).minutesRoundedUp())
        assertEquals(0, 0L.minutesRoundedUp())
        assertEquals(1, 1L.minutesRoundedUp())
        assertEquals(1, 60_000L.minutesRoundedUp())
        assertEquals(2, 60_001L.minutesRoundedUp())
    }

    @Test
    fun sessionTimeIsUsedInsteadOfPositionMs() {
        val stats = calculate(
            items = listOf(
                audiobook(
                    durationMs = hours(12),
                    progress = progress(positionMs = hours(10), updatedOn = today),
                ),
            ),
            sessions = listOf(session(date = today, hour = 10, durationMs = minutes(15))),
        )

        assertEquals(minutes(15), stats.dailyListeningMs)
        assertEquals(minutes(15), stats.weeklyListeningMs)
        assertEquals(minutes(15), stats.totalListeningMs)
        assertEquals(1, stats.currentStreakDays)
        assertEquals(1, stats.longestStreakDays)
        assertEquals(1, stats.activeDays)
    }

    @Test
    fun rewindOrRestartDoesNotReduceLoggedListening() {
        val stats = calculate(
            items = listOf(
                audiobook(
                    durationMs = hours(12),
                    progress = progress(positionMs = minutes(20), updatedOn = today),
                ),
            ),
            sessions = listOf(
                session(date = today, hour = 8, durationMs = minutes(15)),
                session(date = today, hour = 9, durationMs = minutes(10)),
            ),
        )

        assertEquals(minutes(25), stats.dailyListeningMs)
        assertEquals(minutes(25), stats.weeklyListeningMs)
        assertEquals(minutes(25), stats.totalListeningMs)
    }

    @Test
    fun fiveDaySingleBookStreakUsesSessionsDespiteOverwrittenProgressDate() {
        val stats = calculate(
            items = listOf(
                audiobook(
                    durationMs = hours(12),
                    progress = progress(positionMs = hours(10), updatedOn = today),
                ),
            ),
            sessions = (0..4).map { offset ->
                session(
                    date = today.minusDays(offset.toLong()),
                    hour = 12,
                    durationMs = minutes(10),
                )
            },
        )

        assertEquals(5, stats.currentStreakDays)
        assertEquals(5, stats.longestStreakDays)
        assertEquals(5, stats.activeDays)
        assertTrue(stats.chartDays.takeLast(5).all { it.rawValue > 0.0 })
        assertEquals(0.0, stats.chartDays[0].rawValue, 0.0001)
        assertEquals(0.0, stats.chartDays[1].rawValue, 0.0001)
    }

    @Test
    fun streakSurvivesSwitchingBooksAcrossDifferentDays() {
        val bookA = audiobook()
        val bookB = audiobook()
        val stats = calculate(
            items = listOf(bookA, bookB),
            sessions = listOf(
                session(itemId = bookA.item.id, date = today.minusDays(2), durationMs = minutes(10)),
                session(itemId = bookB.item.id, date = today.minusDays(1), durationMs = minutes(10)),
                session(itemId = bookA.item.id, date = today, durationMs = minutes(10)),
            ),
        )

        assertEquals(3, stats.currentStreakDays)
        assertEquals(3, stats.longestStreakDays)
        assertEquals(3, stats.activeDays)
    }

    @Test
    fun streakKeepsOneDayGraceWhenTodayIsQuiet() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(date = today.minusDays(1), durationMs = minutes(20)),
                session(date = today.minusDays(2), durationMs = minutes(20)),
            ),
        )

        assertEquals(2, stats.currentStreakDays)
        assertEquals(2, stats.longestStreakDays)
        assertEquals(2, stats.activeDays)
    }

    @Test
    fun brokenStreakResetsCurrentButRetainsLongest() {
        val stats = calculate(
            items = emptyList(),
            sessions = (3..6).map { offset ->
                session(date = today.minusDays(offset.toLong()), durationMs = minutes(10))
            },
        )

        assertEquals(0, stats.currentStreakDays)
        assertEquals(4, stats.longestStreakDays)
        assertEquals(4, stats.activeDays)
    }

    @Test
    fun overnightSessionSplitsAtLocalMidnight() {
        val newYork = ZoneId.of("America/New_York")
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(
                    date = today.minusDays(1),
                    hour = 23,
                    minute = 40,
                    durationMs = minutes(45),
                    zoneId = newYork,
                ),
            ),
            today = today,
            zoneId = newYork,
        )

        assertEquals(minutes(25), stats.dailyListeningMs)
        assertEquals(minutes(45), stats.weeklyListeningMs)
        assertEquals(minutes(45), stats.totalListeningMs)
        assertEquals(2, stats.currentStreakDays)
        assertEquals(2, stats.longestStreakDays)
        assertEquals(2, stats.activeDays)
        assertEquals(20.0, stats.chartDays[5].rawValue, 0.0001)
        assertEquals(25.0, stats.chartDays[6].rawValue, 0.0001)
        assertEquals(0.8f, stats.chartDays[5].normalizedValue, 0.0001f)
        assertEquals(1.0f, stats.chartDays[6].normalizedValue, 0.0001f)
        assertEquals(0, stats.peakListeningHour)
    }

    @Test
    fun springForwardNightSplitsCleanlyAcrossMidnight() {
        val newYork = ZoneId.of("America/New_York")
        val dstToday = LocalDate.of(2026, 3, 8)
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(
                    date = dstToday.minusDays(1),
                    hour = 23,
                    minute = 30,
                    durationMs = minutes(180),
                    zoneId = newYork,
                ),
            ),
            today = dstToday,
            zoneId = newYork,
        )

        assertEquals(minutes(150), stats.dailyListeningMs)
        assertEquals(minutes(180), stats.weeklyListeningMs)
        assertEquals(minutes(180), stats.totalListeningMs)
        assertEquals(2, stats.currentStreakDays)
        assertEquals(2, stats.longestStreakDays)
        assertEquals(30.0, stats.chartDays[5].rawValue, 0.0001)
        assertEquals(150.0, stats.chartDays[6].rawValue, 0.0001)
        assertEquals(0, stats.peakListeningHour)
    }

    @Test
    fun fallBackNightSplitsCleanlyAcrossMidnightAndRepeatedHour() {
        val newYork = ZoneId.of("America/New_York")
        val dstToday = LocalDate.of(2026, 11, 1)
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(
                    date = dstToday.minusDays(1),
                    hour = 23,
                    minute = 30,
                    durationMs = minutes(240),
                    zoneId = newYork,
                ),
            ),
            today = dstToday,
            zoneId = newYork,
        )

        assertEquals(minutes(210), stats.dailyListeningMs)
        assertEquals(minutes(240), stats.weeklyListeningMs)
        assertEquals(minutes(240), stats.totalListeningMs)
        assertEquals(2, stats.currentStreakDays)
        assertEquals(30.0, stats.chartDays[5].rawValue, 0.0001)
        assertEquals(210.0, stats.chartDays[6].rawValue, 0.0001)
        assertEquals(1, stats.peakListeningHour)
    }

    @Test
    fun malformedAndFutureSessionsAreIgnoredAndTailIsClipped() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                ListeningSessionEntity(libraryItemId = 1L, startedAt = 0L, durationMs = minutes(10)),
                ListeningSessionEntity(libraryItemId = 1L, startedAt = -1_000L, durationMs = minutes(10)),
                session(date = today, hour = 10, durationMs = 0L),
                session(date = today, hour = 10, durationMs = -minutes(5)),
                session(date = today.plusDays(1), hour = 10, durationMs = minutes(10)),
                session(date = today, hour = 23, minute = 50, durationMs = minutes(30)),
                session(date = today, hour = 10, durationMs = minutes(5)),
            ),
        )

        assertEquals(minutes(15), stats.dailyListeningMs)
        assertEquals(minutes(15), stats.weeklyListeningMs)
        assertEquals(minutes(15), stats.totalListeningMs)
        assertEquals(1, stats.activeDays)
        assertEquals(1, stats.currentStreakDays)
        assertEquals(1, stats.longestStreakDays)
    }

    @Test
    fun overflowingSessionEndIsClippedAtToday() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(
                    date = today.minusDays(1),
                    hour = 12,
                    durationMs = Long.MAX_VALUE,
                ),
            ),
        )

        assertEquals(hours(24), stats.dailyListeningMs)
        assertEquals(hours(36), stats.totalListeningMs)
        assertEquals(2, stats.activeDays)
        assertEquals(2, stats.longestStreakDays)
    }

    @Test
    fun ebookAndSessionDatesMergeIntoContinuousStreak() {
        val stats = calculate(
            items = listOf(
                ebook(
                    pageCount = 300,
                    progress = progress(currentPage = 25, updatedOn = today.minusDays(1)),
                ),
            ),
            sessions = listOf(
                session(date = today.minusDays(2), durationMs = minutes(10)),
                session(date = today, durationMs = minutes(15)),
            ),
        )

        assertEquals(3, stats.currentStreakDays)
        assertEquals(3, stats.longestStreakDays)
        assertEquals(3, stats.activeDays)
        assertEquals(25, stats.weeklyPagesRead)
        assertEquals(25, stats.totalPagesRead)
        assertEquals(0, stats.dailyPagesRead)
        assertEquals(10.0, stats.chartDays[4].rawValue, 0.0001)
        assertEquals(25.0, stats.chartDays[5].rawValue, 0.0001)
        assertEquals(15.0, stats.chartDays[6].rawValue, 0.0001)
    }

    @Test
    fun mirroredProgressIsExcludedFromPagesCountsChartAndActivity() {
        val stats = calculate(
            items = listOf(
                ebook(
                    pageCount = 300,
                    progress = progress(currentPage = 30, updatedOn = today),
                ),
                ebook(
                    pageCount = 400,
                    progress = progress(
                        progress = 0.4,
                        currentPage = 120,
                        updatedOn = today.minusDays(1),
                        mirroredFromItemId = 1L,
                    ),
                ),
                ebook(
                    pageCount = 300,
                    progress = progress(
                        progress = 1.0,
                        currentPage = 300,
                        updatedOn = today.minusDays(2),
                        isCompleted = true,
                        mirroredFromItemId = 1L,
                    ),
                ),
                audiobook(
                    progress = progress(
                        progress = 0.5,
                        positionMs = hours(5),
                        updatedOn = today.minusDays(3),
                        mirroredFromItemId = 1L,
                    ),
                ),
            ),
        )

        assertEquals(4, stats.librarySize)
        assertEquals(30, stats.dailyPagesRead)
        assertEquals(30, stats.weeklyPagesRead)
        assertEquals(30, stats.totalPagesRead)
        assertEquals(0, stats.completedCount)
        assertEquals(1, stats.inProgressCount)
        assertEquals(1, stats.activeDays)
        assertEquals(1, stats.currentStreakDays)
        assertEquals(1, stats.longestStreakDays)
        assertEquals(30.0, stats.chartDays[6].rawValue, 0.0001)
        assertEquals(0.0, stats.chartDays[5].rawValue, 0.0001)
        assertEquals(0.0, stats.chartDays[4].rawValue, 0.0001)
        assertEquals(0.0, stats.chartDays[3].rawValue, 0.0001)
    }

    @Test
    fun lastOpenedAtNeverGrantsActivityOrStreak() {
        val stats = calculate(
            items = listOf(
                ebook(openedOn = today, progress = null),
                ebook(
                    openedOn = today,
                    progress = progress(currentPage = 0, updatedOn = today),
                ),
                audiobook(openedOn = today, progress = null),
            ),
        )

        assertEquals(0, stats.currentStreakDays)
        assertEquals(0, stats.longestStreakDays)
        assertEquals(0, stats.activeDays)
        assertEquals(0L, stats.totalListeningMs)
        assertEquals(0, stats.totalPagesRead)
        assertTrue(stats.chartDays.all { it.rawValue == 0.0 })
    }

    @Test
    fun ebookPagesUseCurrentPageThenProgressFallback() {
        val stats = calculate(
            items = listOf(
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

        assertEquals(80, stats.dailyPagesRead)
        assertEquals(280, stats.weeklyPagesRead)
        assertEquals(380, stats.totalPagesRead)
        assertEquals(0.0, stats.chartDays[0].rawValue, 0.0001)
        assertEquals(200.0, stats.chartDays[3].rawValue, 0.0001)
        assertEquals(80.0, stats.chartDays[6].rawValue, 0.0001)
    }

    @Test
    fun weeklyWindowCoversSevenDaysWhileTotalKeepsOlderSessions() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(date = today, hour = 8, durationMs = minutes(10)),
                session(date = today.minusDays(6), hour = 8, durationMs = minutes(20)),
                session(date = today.minusDays(7), hour = 8, durationMs = minutes(40)),
            ),
        )

        assertEquals(minutes(10), stats.dailyListeningMs)
        assertEquals(minutes(30), stats.weeklyListeningMs)
        assertEquals(minutes(70), stats.totalListeningMs)
        assertEquals(3, stats.activeDays)
    }

    @Test
    fun chartBalancesListeningMinutesWithNonMirroredEbookPages() {
        val stats = calculate(
            items = listOf(
                ebook(
                    pageCount = 300,
                    progress = progress(currentPage = 20, updatedOn = today),
                ),
                ebook(
                    pageCount = 300,
                    progress = progress(currentPage = 15, updatedOn = today.minusDays(3)),
                ),
            ),
            sessions = listOf(
                session(date = today, hour = 9, durationMs = minutes(10)),
                session(date = today.minusDays(6), hour = 9, durationMs = minutes(5)),
            ),
        )

        assertEquals(7, stats.chartDays.size)
        assertEquals(today.minusDays(6), stats.chartDays.first().date)
        assertEquals(today, stats.chartDays.last().date)
        assertEquals(5.0, stats.chartDays[0].rawValue, 0.0001)
        assertEquals(15.0, stats.chartDays[3].rawValue, 0.0001)
        assertEquals(30.0, stats.chartDays[6].rawValue, 0.0001)
        assertEquals(1f / 6f, stats.chartDays[0].normalizedValue, 0.0001f)
        assertEquals(0.5f, stats.chartDays[3].normalizedValue, 0.0001f)
        assertEquals(1.0f, stats.chartDays[6].normalizedValue, 0.0001f)
        assertTrue(stats.chartDays.all { it.normalizedValue in 0f..1f })
    }

    @Test
    fun peakListeningHourSplitsAcrossLocalHourBoundaries() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(date = today, hour = 10, minute = 50, durationMs = minutes(30)),
            ),
        )

        assertEquals(11, stats.peakListeningHour)
    }

    @Test
    fun peakListeningHourBreaksTiesByEarliestHour() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(date = today, hour = 14, durationMs = minutes(30)),
                session(date = today, hour = 10, minute = 30, durationMs = minutes(60)),
            ),
        )

        assertEquals(10, stats.peakListeningHour)
    }

    @Test
    fun peakListeningHourIgnoresSessionsOlderThanThirtyDays() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(date = today.minusDays(30), hour = 5, durationMs = hours(2)),
                session(date = today.minusDays(29), hour = 4, durationMs = minutes(15)),
                session(date = today, hour = 10, durationMs = minutes(10)),
            ),
        )

        assertEquals(4, stats.peakListeningHour)
    }

    @Test
    fun peakListeningHourHandlesLordHoweFallBackHalfHourTransition() {
        val lordHowe = ZoneId.of("Australia/Lord_Howe")
        val dstToday = LocalDate.of(2026, 4, 5)
        val startMs = LocalDateTime.of(2026, 4, 5, 1, 45)
            .toInstant(ZoneOffset.ofHoursMinutes(10, 30))
            .toEpochMilli()

        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                ListeningSessionEntity(
                    libraryItemId = 1L,
                    startedAt = startMs,
                    durationMs = minutes(90),
                ),
            ),
            today = dstToday,
            zoneId = lordHowe,
        )

        assertEquals(2, stats.peakListeningHour)
    }

    @Test
    fun peakListeningHourHandlesLordHoweSpringForwardHalfHourTransition() {
        val lordHowe = ZoneId.of("Australia/Lord_Howe")
        val dstToday = LocalDate.of(2026, 10, 4)
        val startMs = LocalDateTime.of(2026, 10, 4, 1, 45)
            .toInstant(ZoneOffset.ofHoursMinutes(10, 30))
            .toEpochMilli()

        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                ListeningSessionEntity(
                    libraryItemId = 1L,
                    startedAt = startMs,
                    durationMs = minutes(90),
                ),
            ),
            today = dstToday,
            zoneId = lordHowe,
        )

        assertEquals(3, stats.peakListeningHour)
    }

    @Test
    fun peakListeningHourIsMinusOneWhenNoSessionFallsInWindow() {
        val stats = calculate(
            items = emptyList(),
            sessions = listOf(
                session(date = today.minusDays(30), hour = 5, durationMs = hours(2)),
            ),
        )

        assertEquals(-1, stats.peakListeningHour)
    }

    @Test
    fun explicitPeakHourOverrideIsHonored() {
        val sessions = listOf(
            session(date = today, hour = 10, durationMs = minutes(30)),
        )

        assertEquals(21, calculate(items = emptyList(), sessions = sessions, peakHour = 21).peakListeningHour)
        assertEquals(-1, calculate(items = emptyList(), sessions = sessions, peakHour = -1).peakListeningHour)
    }

    @Test
    fun totalsIncludeCompletedAndInProgressLibraryItems() {
        val stats = calculate(
            items = listOf(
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

    private fun calculate(
        items: List<LibraryWithProgress>,
        sessions: List<ListeningSessionEntity> = emptyList(),
        today: LocalDate = this.today,
        zoneId: ZoneId = zone,
        peakHour: Int? = null,
    ): StatsSummary = StatsCalculator.calculate(
        items = items,
        sessions = sessions,
        today = today,
        zoneId = zoneId,
        peakHour = peakHour,
    )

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
    ): LibraryWithProgress {
        val id = nextId++
        return LibraryWithProgress(
            item = LibraryItemEntity(
                id = id,
                title = "Title $id",
                author = "Author",
                mediaType = mediaType,
                format = format,
                source = ContentSource.LOCAL,
                durationMs = durationMs,
                pageCount = pageCount,
                lastOpenedAt = openedOn?.let { dayStartMillis(it) },
                isFinished = isFinished,
            ),
            progress = progress?.copy(libraryItemId = id),
        )
    }

    private fun progress(
        progress: Double = 0.0,
        currentPage: Int = 0,
        positionMs: Long = 0L,
        updatedOn: LocalDate = today,
        isCompleted: Boolean = false,
        mirroredFromItemId: Long? = null,
        zoneId: ZoneId = zone,
    ): ProgressEntity =
        ProgressEntity(
            libraryItemId = 0L,
            progress = progress,
            currentPage = currentPage,
            positionMs = positionMs,
            lastUpdatedAt = dayStartMillis(updatedOn, zoneId),
            isCompleted = isCompleted,
            mirroredFromItemId = mirroredFromItemId,
        )

    private fun session(
        itemId: Long = 1L,
        date: LocalDate,
        hour: Int = 12,
        minute: Int = 0,
        durationMs: Long,
        zoneId: ZoneId = zone,
    ): ListeningSessionEntity =
        ListeningSessionEntity(
            libraryItemId = itemId,
            startedAt = date.atTime(hour, minute).atZone(zoneId).toInstant().toEpochMilli(),
            durationMs = durationMs,
        )

    private fun dayStartMillis(date: LocalDate, zoneId: ZoneId = zone): Long =
        date.atStartOfDay(zoneId).toInstant().toEpochMilli()

    private companion object {
        var nextId = 1L

        fun hours(value: Int): Long = value * 3_600_000L

        fun minutes(value: Int): Long = value * 60_000L
    }
}
