package com.forgeandfable.ui.screens.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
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
    onNavigateToLibrary: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToSources: () -> Unit,
) {
    val scrollState = rememberScrollState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 80.dp),
        ) {
            // TopAppBar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(SurfaceDim.copy(alpha = 0.8f))
                    .padding(horizontal = 20.dp)
                    .height(64.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SurfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) { Text("👤", fontSize = 16.sp) }
                Text(
                    "Forge & Fable",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Primary,
                    fontWeight = FontWeight.Bold,
                )
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center,
                ) { Text("🔍", fontSize = 18.sp) }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 24.dp),
            ) {
                // 1. Header
                Text(
                    "Your Statistics",
                    style = MaterialTheme.typography.headlineLarge,
                    color = OnSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Insights into your recent reading and listening journeys.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))

                // 2. Streak card (full width)
                StreakCard(days = 14)
                Spacer(Modifier.height(16.dp))

                // 3. Two-column stats
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    StatCard(
                        icon = "🎧",
                        label = "Time Listened",
                        value = "12.5",
                        unit = "hrs",
                        subtitle = "This Week",
                        accentColor = Primary,
                        modifier = Modifier.weight(1f),
                    )
                    StatCard(
                        icon = "📖",
                        label = "Pages Read",
                        value = "342",
                        unit = "",
                        subtitle = "This Week",
                        accentColor = Tertiary,
                        modifier = Modifier.weight(1f),
                    )
                }

                Spacer(Modifier.height(24.dp))

                // 4. Activity chart
                ActivityChartSection()
                Spacer(Modifier.height(24.dp))

                // 5. Badges
                BadgesSection()
                Spacer(Modifier.height(32.dp))
            }
        }

        // MiniPlayer overlay
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            MiniPlayer(
                title = "The Name of the Wind",
                subtitle = "Patrick Rothfuss",
                progressFraction = 0.33f,
                isPlaying = true,
                onPlayPauseClick = { },
                onReplay10Click = { },
            )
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
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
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
                    .clip(RoundedCornerShape(32.dp))
                    .background(PrimaryContainer.copy(alpha = 0.2f))
                    .padding(4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("🔥", fontSize = 32.sp)
            }
        }
    }
}

@Composable
private fun StatCard(
    icon: String,
    label: String,
    value: String,
    unit: String,
    subtitle: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(icon, fontSize = 18.sp)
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
private fun ActivityChartSection() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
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

        val dayData = listOf(
            "M" to 0.3f, "T" to 0.5f, "W" to 0.9f, "T" to 0.4f,
            "F" to 0.7f, "S" to 0.2f, "S" to 0.1f,
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            dayData.forEach { (label, fraction) ->
                val isWednesday = label == "W"
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height((fraction * 100).dp)
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(
                                if (isWednesday) PrimaryContainer else SurfaceVariant
                            ),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isWednesday) PrimaryContainer else OnSurfaceVariant,
                        fontWeight = if (isWednesday) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}

@Composable
private fun BadgesSection() {
    Column {
        Text(
            "Recent Badges",
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
        )
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BadgeCard(
                emoji = "🌙",
                label = "Night Owl",
                active = true,
                modifier = Modifier.weight(1f),
            )
            BadgeCard(
                emoji = "🏆",
                label = "Bookworm",
                active = true,
                modifier = Modifier.weight(1f),
            )
            BadgeCard(
                emoji = "🔒",
                label = "Speed",
                active = false,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun BadgeCard(
    emoji: String,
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
                .clip(RoundedCornerShape(24.dp))
                .background(if (active) SurfaceVariant else SurfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Text(emoji, fontSize = 22.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (active) OnSurface else OnSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
