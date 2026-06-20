package com.forgeandfable.ui.screens.stats

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.MediaType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class StatsSummary(
    val currentStreakDays: Int = 0,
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

object StatsCalculator {

    fun calculate(
        items: List<LibraryWithProgress>,
        today: LocalDate,
        zoneId: ZoneId,
        peakHour: Int = -1,
    ): StatsSummary {
        val activity = items.mapNotNull { item ->
            item.activityDate(zoneId)?.let { date -> item to date }
        }
        val activityDates = activity.map { it.second }.toSet()
        val weekStart = today.minusDays(6)
        val weeklyItems = activity.filter { (_, date) -> date >= weekStart && date <= today }
        val dailyItems = activity.filter { (_, date) -> date == today }

        val totalListeningMs = items.sumOf { it.listeningMs() }
        val totalPagesRead = items.sumOf { it.pagesRead() }
        val completedCount = items.count { it.isCompleted() }

        val chartRaw = (0L..6L).map { offset ->
            val date = weekStart.plusDays(offset)
            val rawValue = weeklyItems
                .filter { (_, activeDate) -> activeDate == date }
                .sumOf { (item, _) -> item.activityUnits() }
            date to rawValue
        }
        val maxRaw = chartRaw.maxOfOrNull { it.second } ?: 0.0

        return StatsSummary(
            currentStreakDays = calculateCurrentStreak(activityDates, today),
            dailyListeningMs = dailyItems.sumOf { (item, _) -> item.listeningMs() },
            dailyPagesRead = dailyItems.sumOf { (item, _) -> item.pagesRead() },
            weeklyListeningMs = weeklyItems.sumOf { (item, _) -> item.listeningMs() },
            weeklyPagesRead = weeklyItems.sumOf { (item, _) -> item.pagesRead() },
            chartDays = chartRaw.map { (date, rawValue) ->
                ActivityChartDay(
                    date = date,
                    label = date.dayOfWeek.name.first().toString(),
                    rawValue = rawValue,
                    normalizedValue = if (maxRaw > 0.0) (rawValue / maxRaw).toFloat() else 0f,
                )
            },
            librarySize = items.size,
            completedCount = completedCount,
            inProgressCount = items.count { it.isInProgress() },
            totalListeningMs = totalListeningMs,
            totalPagesRead = totalPagesRead,
            activeDays = activityDates.size,
            peakListeningHour = peakHour,
        )
    }

    private fun calculateCurrentStreak(activityDates: Set<LocalDate>, today: LocalDate): Int {
        val startDate = when {
            today in activityDates -> today
            today.minusDays(1) in activityDates -> today.minusDays(1)
            else -> return 0
        }

        var streak = 0
        var cursor = startDate
        while (cursor in activityDates) {
            streak += 1
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun LibraryWithProgress.activityDate(zoneId: ZoneId): LocalDate? {
        val progressTimestamp = progress?.takeIf { it.hasMeaningfulProgress() }?.lastUpdatedAt
        val timestamp = progressTimestamp ?: item.lastOpenedAt
        return timestamp?.let { Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate() }
    }

    private fun ProgressEntity.hasMeaningfulProgress(): Boolean =
        progress > 0.0 || currentPage > 0 || positionMs > 0L || isCompleted

    private fun LibraryWithProgress.listeningMs(): Long {
        if (item.mediaType != MediaType.AUDIOBOOK) return 0L
        val progress = progress ?: return 0L
        return when {
            progress.positionMs > 0L -> progress.positionMs
            item.durationMs > 0L && progress.progress > 0.0 ->
                (item.durationMs * progress.progress.coerceIn(0.0, 1.0)).roundToLong()
            else -> 0L
        }.coerceAtLeast(0L)
    }

    private fun LibraryWithProgress.pagesRead(): Int {
        if (item.mediaType != MediaType.EBOOK) return 0
        val progress = progress ?: return 0
        return when {
            progress.currentPage > 0 -> progress.currentPage
            item.pageCount > 0 && progress.progress > 0.0 ->
                (item.pageCount * progress.progress.coerceIn(0.0, 1.0)).roundToInt()
            else -> 0
        }.coerceAtLeast(0)
    }

    private fun LibraryWithProgress.activityUnits(): Double =
        when (item.mediaType) {
            MediaType.EBOOK -> pagesRead().toDouble()
            MediaType.AUDIOBOOK -> listeningMs() / 3_600_000.0
        }

    private fun LibraryWithProgress.isCompleted(): Boolean =
        item.isFinished || progress?.isCompleted == true

    private fun LibraryWithProgress.isInProgress(): Boolean =
        !isCompleted() &&
            progress != null &&
            (progress.progress > 0.0 || progress.currentPage > 0 || progress.positionMs > 0L)
}
