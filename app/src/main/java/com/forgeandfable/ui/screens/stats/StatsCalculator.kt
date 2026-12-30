package com.forgeandfable.ui.screens.stats

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.ListeningSessionEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.MediaType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.time.zone.ZoneRules
import kotlin.math.roundToInt

data class StatsSummary(
    val currentStreakDays: Int = 0,
    val longestStreakDays: Int = 0,
    val dailyListeningMs: Long = 0L,
    val dailyPagesRead: Int = 0,
    val weeklyListeningMs: Long = 0L,
    val weeklyPagesRead: Int = 0,
    val chartDays: List<ActivityChartDay> = emptyList(),
    val librarySize: Int = 0,
    val completedCount: Int = 0,
    val inProgressCount: Int = 0,
    val totalListeningMs: Long = 0L,
    val totalPagesRead: Int = 0,
    val activeDays: Int = 0,
    val peakListeningHour: Int = -1,
)

fun peakListeningTimeLabel(hour: Int): String = when (hour) {
    in 6..11 -> "Morning"
    in 12..16 -> "Afternoon"
    in 17..20 -> "Evening"
    in 21..23 -> "Late night"
    in 0..5 -> "Overnight"
    else -> ""
}

fun peakListeningTimeRange(hour: Int): String = when (hour) {
    in 6..11 -> "6 AM – 12 PM"
    in 12..16 -> "12 – 5 PM"
    in 17..20 -> "5 – 9 PM"
    in 21..23 -> "9 PM – 12 AM"
    in 0..5 -> "12 – 6 AM"
    else -> ""
}

data class ActivityChartDay(
    val date: LocalDate,
    val label: String,
    val rawValue: Double,
    val normalizedValue: Float,
)

internal fun Long.minutesRoundedUp(): Int =
    if (this <= 0L) 0 else ((this + 59_999L) / 60_000L).toInt()

object StatsCalculator {

    fun calculate(
        items: List<LibraryWithProgress>,
        sessions: List<ListeningSessionEntity> = emptyList(),
        today: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        peakHour: Int? = null,
    ): StatsSummary {
        val dailyMsByDate = splitSessionsByLocalDate(sessions, today, zoneId)
        val ebookActivity = items.mapNotNull { item ->
            item.ebookActivityDate(zoneId)?.let { date -> EbookActivity(date, item.pagesRead()) }
        }
        val ebookPagesByDate = ebookActivity
            .groupBy { it.date }
            .mapValues { (_, activity) -> activity.sumOf { it.pages } }

        val weekStart = today.minusDays(6)
        val dailySessionMs = dailyMsByDate[today] ?: 0L
        val weeklySessionMs = dailyMsByDate
            .filterKeys { date -> date >= weekStart && date <= today }
            .values
            .sum()
        val totalListeningMs = dailyMsByDate.values.sum()
        val weeklyEbookActivity = ebookActivity.filter { it.date >= weekStart && it.date <= today }

        val activeDates = buildSet {
            dailyMsByDate.forEach { (date, durationMs) ->
                if (durationMs > 0L && !date.isAfter(today)) add(date)
            }
            ebookActivity.forEach { activity ->
                if (!activity.date.isAfter(today)) add(activity.date)
            }
        }

        val chartRaw = (0L..6L).map { offset ->
            val date = weekStart.plusDays(offset)
            val rawValue = (dailyMsByDate[date] ?: 0L) / 60_000.0 +
                (ebookPagesByDate[date] ?: 0)
            date to rawValue
        }
        val maxRaw = chartRaw.maxOfOrNull { it.second } ?: 0.0
        val resolvedPeakHour = peakHour ?: calculatePeakListeningHour(sessions, today, zoneId)

        return StatsSummary(
            currentStreakDays = calculateCurrentStreak(activeDates, today),
            longestStreakDays = calculateLongestStreak(activeDates),
            dailyListeningMs = dailySessionMs,
            dailyPagesRead = ebookPagesByDate[today] ?: 0,
            weeklyListeningMs = weeklySessionMs,
            weeklyPagesRead = weeklyEbookActivity.sumOf { it.pages },
            chartDays = chartRaw.map { (date, rawValue) ->
                ActivityChartDay(
                    date = date,
                    label = date.dayOfWeek.name.first().toString(),
                    rawValue = rawValue,
                    normalizedValue = if (maxRaw > 0.0) {
                        (rawValue / maxRaw).toFloat().coerceIn(0f, 1f)
                    } else {
                        0f
                    },
                )
            },
            librarySize = items.size,
            completedCount = items.count { it.isCompleted() },
            inProgressCount = items.count { it.isInProgress() },
            totalListeningMs = totalListeningMs,
            totalPagesRead = items.sumOf { it.pagesRead() },
            activeDays = activeDates.size,
            peakListeningHour = resolvedPeakHour,
        )
    }

    private data class EbookActivity(
        val date: LocalDate,
        val pages: Int,
    )

    private fun splitSessionsByLocalDate(
        sessions: List<ListeningSessionEntity>,
        today: LocalDate,
        zoneId: ZoneId,
    ): Map<LocalDate, Long> {
        val dailyMsByDate = mutableMapOf<LocalDate, Long>()
        for (session in sessions) {
            if (session.startedAt <= 0L || session.durationMs <= 0L) continue
            val endMs = safeEndMs(session.startedAt, session.durationMs)
            var cursorMs = session.startedAt
            while (cursorMs < endMs) {
                val date = Instant.ofEpochMilli(cursorMs).atZone(zoneId).toLocalDate()
                if (date.isAfter(today)) break
                val nextDayStartMs = date.plusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
                if (nextDayStartMs <= cursorMs) break
                val sliceEndMs = minOf(endMs, nextDayStartMs)
                val durationMs = sliceEndMs - cursorMs
                if (durationMs > 0L) {
                    val existing = dailyMsByDate[date] ?: 0L
                    dailyMsByDate[date] = if (durationMs > Long.MAX_VALUE - existing) {
                        Long.MAX_VALUE
                    } else {
                        existing + durationMs
                    }
                }
                cursorMs = sliceEndMs
            }
        }
        return dailyMsByDate
    }

    private fun calculatePeakListeningHour(
        sessions: List<ListeningSessionEntity>,
        today: LocalDate,
        zoneId: ZoneId,
    ): Int {
        val firstDay = today.minusDays(29)
        val windowStartMs = firstDay.atStartOfDay(zoneId).toInstant().toEpochMilli()
        val hourTotals = LongArray(24)
        for (session in sessions) {
            if (session.startedAt <= 0L || session.durationMs <= 0L) continue
            val endMs = safeEndMs(session.startedAt, session.durationMs)
            if (endMs <= windowStartMs) continue
            var cursorMs = maxOf(session.startedAt, windowStartMs)
            while (cursorMs < endMs) {
                val cursor = Instant.ofEpochMilli(cursorMs).atZone(zoneId)
                val date = cursor.toLocalDate()
                if (date.isAfter(today)) break
                val nextHourMs = nextHourBoundaryMs(cursor, cursorMs, zoneId) ?: break
                val sliceEndMs = minOf(endMs, nextHourMs)
                val durationMs = sliceEndMs - cursorMs
                if (durationMs > 0L && !date.isBefore(firstDay)) {
                    hourTotals[cursor.hour] += durationMs
                }
                cursorMs = sliceEndMs
            }
        }
        var bestHour = -1
        var bestTotalMs = 0L
        for (hour in hourTotals.indices) {
            if (hourTotals[hour] > bestTotalMs) {
                bestTotalMs = hourTotals[hour]
                bestHour = hour
            }
        }
        return bestHour
    }

    private fun nextHourBoundaryMs(
        cursor: ZonedDateTime,
        cursorMs: Long,
        zoneId: ZoneId,
    ): Long? {
        val rules = zoneId.rules
        val transitionMs = rules.nextTransition(cursor.toInstant())
            ?.instant
            ?.toEpochMilli()
            ?.takeIf { it > cursorMs }
        val wallClockBoundaryMs = nextWallClockHourBoundaryMs(cursor, cursorMs, rules)
        return listOfNotNull(transitionMs, wallClockBoundaryMs).minOrNull()
    }

    private fun nextWallClockHourBoundaryMs(
        cursor: ZonedDateTime,
        cursorMs: Long,
        rules: ZoneRules,
    ): Long? {
        var localBoundary = cursor.toLocalDateTime()
            .truncatedTo(ChronoUnit.HOURS)
            .plusHours(1)
        while (true) {
            val offsets = rules.getValidOffsets(localBoundary)
            if (offsets.isNotEmpty()) {
                val candidateMs = offsets
                    .map { offset -> localBoundary.toInstant(offset).toEpochMilli() }
                    .filter { instantMs -> instantMs > cursorMs }
                    .minOrNull()
                if (candidateMs != null) return candidateMs
            }
            localBoundary = localBoundary.plusHours(1)
        }
    }

    private fun safeEndMs(startMs: Long, durationMs: Long): Long =
        if (durationMs > Long.MAX_VALUE - startMs) Long.MAX_VALUE else startMs + durationMs

    private fun calculateCurrentStreak(activeDates: Set<LocalDate>, today: LocalDate): Int {
        val startDate = when {
            today in activeDates -> today
            today.minusDays(1) in activeDates -> today.minusDays(1)
            else -> return 0
        }

        var streak = 0
        var cursor = startDate
        while (cursor in activeDates) {
            streak += 1
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun calculateLongestStreak(activeDates: Set<LocalDate>): Int {
        if (activeDates.isEmpty()) return 0
        val sorted = activeDates.sorted()
        var longest = 1
        var run = 1
        for (index in 1 until sorted.size) {
            if (sorted[index] == sorted[index - 1].plusDays(1)) {
                run += 1
            } else {
                run = 1
            }
            if (run > longest) longest = run
        }
        return longest
    }

    private fun LibraryWithProgress.ebookActivityDate(zoneId: ZoneId): LocalDate? {
        if (item.mediaType != MediaType.EBOOK) return null
        val progress = progress ?: return null
        if (progress.mirroredFromItemId != null) return null
        if (progress.lastUpdatedAt <= 0L) return null
        val pages = pagesRead()
        val hasMeaningfulReading = pages > 0 || progress.progress > 0.0 || progress.isCompleted
        if (!hasMeaningfulReading) return null
        return Instant.ofEpochMilli(progress.lastUpdatedAt).atZone(zoneId).toLocalDate()
    }

    private fun LibraryWithProgress.pagesRead(): Int {
        if (item.mediaType != MediaType.EBOOK) return 0
        val progress = nonMirroredProgress() ?: return 0
        return when {
            progress.currentPage > 0 -> progress.currentPage
            item.pageCount > 0 && progress.progress > 0.0 ->
                (item.pageCount * progress.progress.coerceIn(0.0, 1.0)).roundToInt()
            else -> 0
        }.coerceAtLeast(0)
    }

    private fun LibraryWithProgress.nonMirroredProgress(): ProgressEntity? =
        progress?.takeIf { it.mirroredFromItemId == null }

    private fun LibraryWithProgress.isCompleted(): Boolean =
        item.isFinished || nonMirroredProgress()?.isCompleted == true

    private fun LibraryWithProgress.isInProgress(): Boolean {
        val progress = nonMirroredProgress() ?: return false
        return !isCompleted() &&
            (progress.progress > 0.0 || progress.currentPage > 0 || progress.positionMs > 0L)
    }
}
