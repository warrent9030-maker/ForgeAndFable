package com.forgeandfable.ui.screens.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material3.Icon
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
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
    onNavigateToLibrary: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToSources: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToPlayer: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val summary = uiState.summary
    val playerState = uiState.playbackState
    val scrollState = rememberScrollState()
    val hasMiniPlayer = playerState.libraryItemId != null && playerState.durationMs > 0L

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (hasMiniPlayer) 156.dp else 80.dp),
        ) {
            ForgeTopAppBar(
                title = "Forge & Fable",
                onSettingsClick = onNavigateToSettings,
                onSearchClick = onNavigateToSearch,
            )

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
                Text("Reading Statistics", style = MaterialTheme.typography.headlineLarge, color = OnSurface)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Insights into your recent reading and listening journeys.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))

                // 2. Streak card (full width)
                StreakCard(days = summary.currentStreakDays)
                Spacer(Modifier.height(16.dp))

                // 3. Two-column stats
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    StatCard(
                        icon = StatIcon.Schedule,
                        label = "Time Listened",
                        value = uiState.weeklyListeningText,
                        unit = uiState.weeklyListeningUnit,
                        subtitle = "This Week",
                        accentColor = Primary,
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        icon = StatIcon.Book,
                        label = "Pages Read",
                        value = uiState.weeklyPagesText,
                        unit = "",
                        subtitle = "This Week",
                        accentColor = Tertiary,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(24.dp))

                // 4. Activity chart
                ActivityChartSection(days = summary.chartDays)
                Spacer(Modifier.height(24.dp))

                // 5. Badges
                LibraryTotalsSection(badges = uiState.badges)
                Spacer(Modifier.height(32.dp))
            }
        }

        if (hasMiniPlayer) {
            val playbackProgress = PlaybackUx.progressMetrics(playerState)
            val currentChapterLabel = PlaybackUx.displayCurrentChapterLabel(playerState)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 20.dp, end = 20.dp, bottom = 76.dp),
            ) {
                MiniPlayer(
                    title = playerState.currentTitle.ifBlank { "Nothing playing" },
                    subtitle = currentChapterLabel.ifBlank { playerState.currentAuthor },
                    progressFraction = playbackProgress.chapterProgressFraction,
                    trailingSubtitle = PlaybackUx.bookRemainingLabel(playbackProgress.bookRemainingMs),
                    isPlaying = playerState.isPlaying,
                    coverUrl = playerState.coverUrl,
                    onPlayPauseClick = viewModel::togglePlayPause,
                    onReplay10Click = viewModel::previousChapter,
                    onForward10Click = viewModel::nextChapter,
                    onClick = onNavigateToPlayer,
                )
            }
        }

        ForgeBottomNavBar(
            selected = BottomNavDestination.STATS,
            onSelect = { dest ->
                when (dest) {
                    BottomNavDestination.LIBRARY -> onNavigateToLibrary()
                    BottomNavDestination.DISCOVER -> onNavigateToDiscover()
                    BottomNavDestination.SOURCES -> onNavigateToSources()
                    else -> { }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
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
                        "Days",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurfaceVariant,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(SurfaceContainerHighest)
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.BookmarkBorder,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(28.dp),
                )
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
        StatsBadgeType.Library -> Icons.Outlined.LibraryBooks
        StatsBadgeType.Hours -> Icons.Outlined.Schedule
        StatsBadgeType.Pages -> Icons.Outlined.AutoStories
        StatsBadgeType.ActiveDays -> Icons.Outlined.Timeline
        StatsBadgeType.InProgress -> Icons.Outlined.BookmarkBorder
    }
