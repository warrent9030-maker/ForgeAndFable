package com.forgeandfable.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.WhiteOverlay10
import com.forgeandfable.ui.theme.WhiteOverlay5
import com.forgeandfable.ui.components.ForgeCoverImage

// ─── Navigation Destination ──────────────────────────────────────

enum class BottomNavDestination(
    val label: String,
    val icon: String,       // Material icon name — use via ImageVector or resource
    val route: String,
) {
    LIBRARY("Library", "library_books", "library"),
    DISCOVER("Discover", "explore", "discover"),
    SOURCES("Sources", "auto_stories", "sources"),
    STATS("Stats", "leaderboard", "stats"),
}

// ─── Bottom Navigation Bar ───────────────────────────────────────

@Composable
fun ForgeBottomNavBar(
    selected: BottomNavDestination,
    onSelect: (BottomNavDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(
                color = SurfaceContainerLow.copy(alpha = 0.9f),
                shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp),
            )
            .padding(horizontal = 4.dp, vertical = 12.dp)
            .then(
                Modifier
                    .background(SurfaceContainerLow)
                    .padding(bottom = 8.dp)
            ),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomNavDestination.entries.forEach { dest ->
            val isSelected = dest == selected
            val tint by animateColorAsState(
                targetValue = if (isSelected) Primary else OnSurfaceVariant,
                label = "tint",
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(64.dp)
                    .clickable { onSelect(dest) },
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .then(
                            if (isSelected) Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(PrimaryContainer.copy(alpha = 0.2f))
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    // Material icon placeholder — replace with actual icon composable
                    Text(
                        text = when (dest) {
                            BottomNavDestination.LIBRARY -> "📚"
                            BottomNavDestination.DISCOVER -> "🔍"
                            BottomNavDestination.SOURCES -> "📖"
                            BottomNavDestination.STATS -> "📊"
                        },
                        fontSize = 20.sp,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = dest.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = tint,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ─── Top App Bar ─────────────────────────────────────────────────

@Composable
fun ForgeTopAppBar(
    title: String,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceDim.copy(alpha = 0.8f))
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Avatar placeholder
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(SurfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text("👤", fontSize = 16.sp)
        }

        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = Primary,
            fontWeight = FontWeight.Bold,
        )

        // Settings button
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable(onClick = onSettingsClick),
            contentAlignment = Alignment.Center,
        ) {
            Text("⚙️", fontSize = 20.sp)
        }
    }
}

// ─── Toggle Card (TorBox Connection) ──────────────────────────────

@Composable
fun ToggleCard(
    icon: String,
    title: String,
    subtitle: String,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainer)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(icon, fontSize = 24.sp)
        }

        Spacer(Modifier.width(16.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }

        // Custom toggle
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (isChecked) PrimaryContainer else SurfaceContainerHighest)
                .clickable { onCheckedChange(!isChecked) }
                .padding(2.dp),
            contentAlignment = if (isChecked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isChecked) Color.White else OnSurface),
            )
        }
    }
}

// ─── Provider Card ──────────────────────────────────────────────

@Composable
fun ProviderCard(
    icon: String,
    name: String,
    meta: String,
    status: ProviderStatus,
    onDeleteClick: () -> Unit,
    onRefreshClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val metaColor = when (status) {
        ProviderStatus.ACTIVE -> Primary.copy(alpha = 0.8f)
        ProviderStatus.ERROR -> MaterialTheme.colorScheme.error
        ProviderStatus.DISABLED -> OnSurfaceVariant
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(icon, fontSize = 20.sp)
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
            )
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = metaColor,
            )
        }

        if (onRefreshClick != null) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onRefreshClick),
                contentAlignment = Alignment.Center,
            ) {
                Text("🔄", fontSize = 16.sp)
            }
        }

        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onDeleteClick),
            contentAlignment = Alignment.Center,
        ) {
            Text("🗑️", fontSize = 16.sp)
        }
    }
}

enum class ProviderStatus { ACTIVE, ERROR, DISABLED }

// ─── Mini Player ─────────────────────────────────────────────────

@Composable
fun MiniPlayer(
    title: String,
    subtitle: String,
    progressFraction: Float,   // 0f … 1f
    isPlaying: Boolean,
    coverUrl: String? = null,
    onPlayPauseClick: () -> Unit,
    onReplay10Click: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainer.copy(alpha = 0.8f))
            .padding(4.dp),
    ) {
        Column {
            // Progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(SurfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .height(4.dp)
                        .background(PrimaryContainer),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Cover image (or fallback placeholder)
                ForgeCoverImage(
                    url = coverUrl,
                    fallbackEmoji = if (title.contains("audio", ignoreCase = true)) "🎧" else "📖",
                    fallbackLabel = title,
                    modifier = Modifier.size(48.dp),
                )

                Spacer(Modifier.width(12.dp))

                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                // Replay 10s
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(onClick = onReplay10Click),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("⏪", fontSize = 16.sp)
                }

                Spacer(Modifier.width(4.dp))

                // Play / Pause
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(SurfaceContainerHighest)
                        .clickable(onClick = onPlayPauseClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (isPlaying) "⏸️" else "▶️",
                        fontSize = 20.sp,
                    )
                }
            }
        }
    }
}
