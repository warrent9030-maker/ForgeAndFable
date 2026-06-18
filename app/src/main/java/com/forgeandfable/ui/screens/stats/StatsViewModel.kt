package com.forgeandfable.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.local.dao.ListeningSessionDao
import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import javax.inject.Inject

data class StatsUiState(
    val summary: StatsSummary = StatsCalculator.calculate(
        items = emptyList(),
        today = LocalDate.now(),
        zoneId = ZoneId.systemDefault(),
    ),
    val weeklyListeningText: String = "0",
    val weeklyListeningUnit: String = "hrs",
    val weeklyPagesText: String = "0",
    val dailyPageGoalPercent: Float = 0f,
    val dailyMinutesGoalPercent: Float = 0f,
    val weeklyPageGoalPercent: Float = 0f,
    val weeklyMinutesGoalPercent: Float = 0f,
    val dailyPageGoal: Int = 0,
    val dailyMinutesGoal: Int = 0,
    val weeklyPageGoal: Int = 0,
    val weeklyMinutesGoal: Int = 0,
    val badges: List<StatsBadgeUi> = emptyList(),
    val peakListeningText: String = "",
    val isLoading: Boolean = true,
)

data class StatsBadgeUi(
    val type: StatsBadgeType,
    val value: String,
    val label: String,
)

enum class StatsBadgeType { Completed, Library, Hours, Pages, ActiveDays, InProgress }

@HiltViewModel
class StatsViewModel @Inject constructor(
    libraryRepository: LibraryRepository,
    userSettingsDao: UserSettingsDao,
    listeningSessionDao: ListeningSessionDao,
) : ViewModel() {

    private val zoneId = ZoneId.systemDefault()

    private val thirtyDaysAgoEpochMs: Long =
        LocalDate.now(zoneId).minus(30, ChronoUnit.DAYS)
            .atStartOfDay(zoneId)
            .toInstant()
            .toEpochMilli()

    val uiState: StateFlow<StatsUiState> =
        combine(
            libraryRepository.observeAll(),
            userSettingsDao.observe(),
            listeningSessionDao.observeHourlyListeningSince(thirtyDaysAgoEpochMs),
        ) { items, settingsOrNull, hourlyListening ->
            Triple(items, settingsOrNull ?: UserSettingsEntity(), hourlyListening)
        }
            .map { (items, settings, hourlyListening) ->
                val peakHour = hourlyListening.maxByOrNull { it.totalMs }?.hour ?: -1
                val summary = StatsCalculator.calculate(
                    items = items,
                    today = LocalDate.now(zoneId),
                    zoneId = zoneId,
                    peakHour = peakHour,
                )
                val peakLabel = peakListeningTimeLabel(peakHour)
                val peakText = if (peakLabel.isNotEmpty()) "Peak: $peakLabel" else ""
                StatsUiState(
                    summary = summary,
                    weeklyListeningText = formatHours(summary.weeklyListeningMs),
                    weeklyListeningUnit = "hrs",
                    weeklyPagesText = summary.weeklyPagesRead.toString(),
                    dailyPageGoalPercent = goalPercent(summary.dailyPagesRead, settings.dailyPageGoal),
                    dailyMinutesGoalPercent = goalPercent(summary.dailyListeningMs.minutesRoundedUp(), settings.dailyMinutesGoal),
                    weeklyPageGoalPercent = goalPercent(summary.weeklyPagesRead, settings.weeklyPageGoal),
                    weeklyMinutesGoalPercent = goalPercent(summary.weeklyListeningMs.minutesRoundedUp(), settings.weeklyMinutesGoal),
                    dailyPageGoal = settings.dailyPageGoal,
                    dailyMinutesGoal = settings.dailyMinutesGoal,
                    weeklyPageGoal = settings.weeklyPageGoal,
                    weeklyMinutesGoal = settings.weeklyMinutesGoal,
                    badges = summary.toBadges(),
                    peakListeningText = peakText,
                    isLoading = false,
                )
            }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = StatsUiState(),
        )

    private fun StatsSummary.toBadges(): List<StatsBadgeUi> =
        listOf(
            StatsBadgeUi(StatsBadgeType.Completed, completedCount.toString(), "Completed"),
            StatsBadgeUi(StatsBadgeType.Library, librarySize.toString(), "In Library"),
            StatsBadgeUi(StatsBadgeType.Hours, formatHours(totalListeningMs), "Hours Logged"),
            StatsBadgeUi(StatsBadgeType.Pages, totalPagesRead.toString(), "Pages Logged"),
            StatsBadgeUi(StatsBadgeType.ActiveDays, activeDays.toString(), "Active Days"),
            StatsBadgeUi(StatsBadgeType.InProgress, inProgressCount.toString(), "In Progress"),
        )

    private fun formatHours(milliseconds: Long): String {
        if (milliseconds <= 0L) return "0"
        val hours = milliseconds / 3_600_000.0
        return if (hours < 10.0 || hours % 1.0 != 0.0) {
            String.format(Locale.US, "%.1f", hours).trimEnd('0').trimEnd('.')
        } else {
            hours.toInt().toString()
        }
    }

    private fun goalPercent(actual: Int, goal: Int): Float =
        if (goal <= 0) 0f else (actual.toFloat() / goal).coerceIn(0f, 1f)

    private fun Long.minutesRoundedUp(): Int =
        if (this <= 0L) 0 else ((this + 59_999L) / 60_000L).toInt()

    fun refresh() {
        // Stats are derived from Room flows; collecting uiState recomputes automatically.
    }
}
