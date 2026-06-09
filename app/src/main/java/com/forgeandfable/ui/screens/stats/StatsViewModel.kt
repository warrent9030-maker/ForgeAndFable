package com.forgeandfable.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeandfable.data.repository.LibraryRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.ZoneId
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
    val badges: List<StatsBadgeUi> = emptyList(),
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
) : ViewModel() {

    private val zoneId = ZoneId.systemDefault()

    val uiState: StateFlow<StatsUiState> =
        libraryRepository.observeAll()
            .map { items ->
                val summary = StatsCalculator.calculate(
                    items = items,
                    today = LocalDate.now(zoneId),
                    zoneId = zoneId,
                )
                StatsUiState(
                    summary = summary,
                    weeklyListeningText = formatHours(summary.weeklyListeningMs),
                    weeklyListeningUnit = "hrs",
                    weeklyPagesText = summary.weeklyPagesRead.toString(),
                    badges = summary.toBadges(),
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

    fun refresh() {
        // Stats are derived from Room flows; collecting uiState recomputes automatically.
    }
}
