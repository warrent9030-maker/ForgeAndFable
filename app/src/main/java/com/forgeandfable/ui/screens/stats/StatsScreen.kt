package com.forgeandfable.ui.screens.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.Refresh
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceVariant
import com.forgeandfable.ui.theme.Tertiary

/**
 * Stats screen — translated from the Stats HTML section.
 *
 * Sections:
 *   1. Header with streak (full-width bento)
 *   2. Time Listened + Pages Read (2-column)
 *   3. Activity chart (last 7 days)
 *   4. Recent Badges (3-column grid)
 *   5. MiniPlayer + BottomNav
 */
@Composable
fun StatsScreen(
    viewModel: StatsViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateBack: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val summary = uiState.summary
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            if (onNavigateBack != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = Primary,
                        )
                    }
                    Text(
                        "Stats",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurface,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Settings",
                            tint = OnSurface,
                        )
                    }
                }
            } else {
                ForgeTopAppBar(
                    title = "Stats",
                    onSettingsClick = onNavigateToSettings,
                    onSearchClick = onNavigateToSearch,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 24.dp),
            ) {
                // 1. Header
                Text("READING STATISTICS", style = MaterialTheme.typography.labelSmall, color = Primary)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Reading Statistics",
                        style = MaterialTheme.typography.headlineLarge,
                        color = OnSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = viewModel::refresh) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Refresh statistics",
                            tint = Primary,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Insights into your recent reading and listening journeys.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))

                // UI UX Batch 3: zero-state hero. When the user has no data
                // (streak=0, no listening, no reading, no goals set), collapse
                // the 6 zero-value cards into one prominent CTA. As soon as
                // any data appears, fall through to the full layout below.
                val isEmptyState = summary.currentStreakDays == 0 &&
                    summary.weeklyListeningMs == 0L &&
                    summary.weeklyPagesRead == 0 &&
                    summary.dailyPagesRead == 0 &&
                    summary.dailyListeningMs == 0L &&
                    summary.totalListeningMs == 0L &&
                    summary.totalPagesRead == 0 &&
                    summary.activeDays == 0 &&
                    summary.completedCount == 0 &&
                    summary.inProgressCount == 0
                if (isEmptyState) {
                    EmptyStatsHero(
                        onStartSession = onNavigateToSearch,
                    )
                    return@Column
                }

                // 2. UI UX Batch 4: streak is the visual anchor. Big full-width
                // hero card with the streak number as the dominant element,
                // weekly stats inlined below as secondary context.
                PopulatedStreakHero(
                    streakDays = summary.currentStreakDays,
                    weeklyListeningText = uiState.weeklyListeningText,
                    weeklyListeningUnit = uiState.weeklyListeningUnit,
                    weeklyPagesText = uiState.weeklyPagesText,
                )
                Spacer(Modifier.height(20.dp))

                // 3. Today's Goals (compact single-row progress)
                TodayGoalsSection(uiState = uiState)
                Spacer(Modifier.height(20.dp))

                // 3b. Peak listening time insight
                if (uiState.peakListeningText.isNotEmpty()) {
                    PeakListeningCard(
                        peakLabel = uiState.peakListeningText,
                    )
                    Spacer(Modifier.height(24.dp))
                }

                // 4. Activity chart
                ActivityChartSection(days = summary.chartDays)
                Spacer(Modifier.height(24.dp))

                // 5. Badges
                LibraryTotalsSection(badges = uiState.badges)
                Spacer(Modifier.height(32.dp))
            }
        }
    }
}

@Composable
private fun TodayGoalsSection(uiState: StatsUiState) {
    // UI UX Batch 4: demoted from 2 big circle cards to a single compact
    // panel with two horizontal progress bars. Keeps the info, drops the
    // visual weight — the streak hero is the focal point now.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceContainerLow)
            .padding(16.dp),
    ) {
        Text(
            "TODAY'S GOALS",
            style = MaterialTheme.typography.labelSmall,
            color = Primary,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(12.dp))
        GoalProgressRow(
            label = "Pages",
            actual = uiState.summary.dailyPagesRead,
            goal = uiState.dailyPageGoal,
            percent = uiState.dailyPageGoalPercent,
            accentColor = Tertiary,
        )
        Spacer(Modifier.height(14.dp))
        GoalProgressRow(
            label = "Minutes",
            actual = uiState.summary.dailyListeningMs.minutesRoundedUp(),
            goal = uiState.dailyMinutesGoal,
            percent = uiState.dailyMinutesGoalPercent,
            accentColor = Primary,
        )
    }
}

@Composable
private fun GoalProgressRow(
    label: String,
    actual: Int,
    goal: Int,
    percent: Float,
    accentColor: Color,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = OnSurface,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (goal <= 0) "No goal set" else "$actual / $goal",
                style = MaterialTheme.typography.labelMedium,
                color = if (goal > 0 && percent >= 1f) accentColor else OnSurfaceVariant,
                fontWeight = if (goal > 0 && percent >= 1f) FontWeight.Bold else FontWeight.Normal,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { if (goal <= 0) 0f else percent.coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = accentColor,
            trackColor = SurfaceContainerHighest,
        )
    }
}

@Composable
private fun GoalProgressCard(
    label: String,
    actual: Int,
    goal: Int,
    percent: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { if (goal <= 0) 0f else percent },
                modifier = Modifier.size(58.dp),
                color = accentColor,
                trackColor = SurfaceContainerHighest,
            )
            if (goal > 0 && percent >= 1f) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(24.dp),
                )
            } else {
                Text(
                    if (goal <= 0) "—" else "${(percent * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
        )
        Text(
            if (goal <= 0) "No goal" else "$actual / $goal",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun StreakCard(days: Int) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(SurfaceContainerLow)
            .padding(24.dp),
    ) {
        // Decorative glow
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(128.dp)
                .background(
                    Brush.radialGradient(
                        listOf(PrimaryContainer.copy(alpha = 0.2f), Color.Transparent)
                    )
                ),
        )

        // UI UX Batch 4: removed the bookmark icon — it was decorative noise
        // that read as 'save this streak'. Plural fix: '1 Day' vs '2 Days'.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Current Streak",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "$days",
                        style = MaterialTheme.typography.displayLarge,
                        color = OnSurface,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (days == 1) "Day" else "Days",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurfaceVariant,
                    )
                }
            }
        }
    }
}

private enum class StatIcon { Schedule, Book }

@Composable
private fun StatCard(
    icon: StatIcon,
    label: String,
    value: String,
    unit: String,
    subtitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    goalActual: Int = 0,
    goalTarget: Int = 0,
    goalPercent: Float = 0f,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(2.dp))
            .background(SurfaceContainerLow)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (icon == StatIcon.Schedule) Icons.Outlined.Schedule else Icons.Outlined.AutoStories,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = accentColor,
            )
        }
        Spacer(Modifier.height(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineLarge,
            color = OnSurface,
        )
        if (unit.isNotBlank()) {
            Text(
                unit,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (goalTarget > 0) {
            Spacer(Modifier.height(10.dp))
            LinearGoalBar(
                actual = goalActual,
                goal = goalTarget,
                percent = goalPercent,
                color = accentColor,
            )
        }
    }
}

@Composable
private fun LinearGoalBar(
    actual: Int,
    goal: Int,
    percent: Float,
    color: Color,
) {
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(SurfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(percent.coerceIn(0f, 1f))
                    .height(5.dp)
                    .background(color),
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "$actual / $goal goal",
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun ActivityChartSection(days: List<ActivityChartDay>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(SurfaceContainerLow)
            .padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                "Activity",
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
            )
            Text(
                "Last 7 Days",
                style = MaterialTheme.typography.labelMedium,
                color = OnSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            days.forEach { day ->
                val isActive = day.rawValue > 0.0
                val barHeight = (day.normalizedValue * 100).coerceAtLeast(if (isActive) 8f else 0f).dp
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(barHeight)
                            .clip(RoundedCornerShape(topStart = 1.dp, topEnd = 1.dp))
                            .background(
                                if (isActive) Primary else SurfaceVariant.copy(alpha = 0.45f)
                            ),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        day.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isActive) Primary else OnSurfaceVariant,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun LibraryTotalsSection(badges: List<StatsBadgeUi>) {
    Column {
        Text(
            "Library Totals",
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
        )
        Spacer(Modifier.height(12.dp))

        badges.chunked(3).forEach { rowBadges ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowBadges.forEach { badge ->
                    BadgeCard(
                        icon = badge.icon(),
                        value = badge.value,
                        label = badge.label,
                        active = badge.value != "0",
                        modifier = Modifier.weight(1f),
                    )
                }
                repeat(3 - rowBadges.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun BadgeCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    value: String,
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha = if (active) 1f else 0.5f
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer.copy(alpha = alpha))
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (active) SurfaceVariant else SurfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (active) Primary else OnSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            color = if (active) OnSurface else OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) OnSurface else OnSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun StatsBadgeUi.icon() =
    when (type) {
        StatsBadgeType.Completed -> Icons.Outlined.CheckCircle
        StatsBadgeType.Library -> Icons.AutoMirrored.Outlined.LibraryBooks
        StatsBadgeType.Hours -> Icons.Outlined.Schedule
        StatsBadgeType.Pages -> Icons.Outlined.AutoStories
        StatsBadgeType.ActiveDays -> Icons.Outlined.Timeline
        StatsBadgeType.InProgress -> Icons.Outlined.BookmarkBorder
    }

@Composable
private fun PeakListeningCard(peakLabel: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .padding(16.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.Schedule,
                contentDescription = null,
                tint = Primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    peakLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    color = OnSurface,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    "Based on your last 30 days",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
        }
    }
}

// UI UX Batch 4: populated-state hero. The streak is the visual anchor;
// weekly stats get inlined below as secondary context. Replaces the old
// 6-card stack where streak was buried in row 1.
@Composable
private fun PopulatedStreakHero(
    streakDays: Int,
    weeklyListeningText: String,
    weeklyListeningUnit: String,
    weeklyPagesText: String,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        SurfaceContainer,
                        SurfaceContainerHigh,
                    ),
                ),
            )
            .padding(28.dp),
    ) {
        // Decorative top-right glow (kept from old StreakCard).
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 32.dp, y = (-32).dp)
                .size(140.dp)
                .background(
                    Brush.radialGradient(
                        listOf(PrimaryContainer.copy(alpha = 0.18f), Color.Transparent)
                    )
                ),
        )

        Column {
            // Eyebrow + streak number
            Text(
                "CURRENT STREAK",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    "$streakDays",
                    style = MaterialTheme.typography.displayLarge,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (streakDays == 1) "Day" else "Days",
                    style = MaterialTheme.typography.titleLarge,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            Spacer(Modifier.height(20.dp))
            // Inline secondary stats — Time Listened + Pages Read side by side,
            // dimmer so the streak number stays the focal point.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                HeroSecondaryStat(
                    label = "Time listened",
                    value = weeklyListeningText,
                    unit = weeklyListeningUnit,
                    modifier = Modifier.weight(1f),
                )
                HeroSecondaryStat(
                    label = "Pages read",
                    value = weeklyPagesText,
                    unit = "",
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "This Week",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

@Composable
private fun HeroSecondaryStat(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant.copy(alpha = 0.7f),
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                value,
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
            )
            if (unit.isNotEmpty()) {
                Spacer(Modifier.width(4.dp))
                Text(
                    unit,
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

// UI UX Batch 3: zero-state hero. Replaces the 6 empty cards with one big
// "0 days" number + framing message + a "Start a session" CTA. As soon as
// the user has any reading/listening data, the parent falls through to the
// full StatsScreen layout (no regression for populated users).
@Composable
private fun EmptyStatsHero(
    onStartSession: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    colors = listOf(
                        SurfaceContainer,
                        SurfaceContainerHigh,
                    ),
                ),
            )
            .border(
                width = 1.dp,
                color = androidx.compose.ui.graphics.Color.Transparent,
                shape = RoundedCornerShape(18.dp),
            )
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "CURRENT STREAK",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    "0",
                    style = MaterialTheme.typography.displayLarge,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "days",
                    style = MaterialTheme.typography.titleLarge,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Listen or read for 1 minute today to start your streak.",
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Primary,
                modifier = Modifier.clickable(onClick = onStartSession),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = androidx.compose.ui.graphics.Color.Black,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        "Start a session",
                        style = MaterialTheme.typography.titleSmall,
                        color = androidx.compose.ui.graphics.Color.Black,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Text(
                "Set daily goals in Settings → Reading Goals",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurfaceVariant.copy(alpha = 0.7f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}
