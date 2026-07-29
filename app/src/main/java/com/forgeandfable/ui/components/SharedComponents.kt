package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.WhiteOverlay10
import com.forgeandfable.ui.theme.WhiteOverlay5
import com.forgeandfable.ui.components.ForgeCoverImage
import androidx.compose.ui.graphics.vector.ImageVector

// ─── Navigation Destination ──────────────────────────────────────

@Composable
fun ForgeEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = Primary, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = OnSurface, fontWeight = FontWeight.Bold)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryContainer, contentColor = Background),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun ForgeErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) {
    ForgeEmptyState(
        icon = Icons.Filled.ErrorOutline,
        title = "Something went wrong",
        subtitle = message,
        actionLabel = if (onRetry != null) "Retry" else null,
        onAction = onRetry,
        modifier = modifier,
    )
}

@Composable
fun ForgeShimmerPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(WhiteOverlay10),
    )
}

enum class BottomNavDestination(
    val label: String,
    val icon: ImageVector,
    val route: String,
) {
    LIBRARY("Library", Icons.AutoMirrored.Filled.LibraryBooks, "library"),
    DISCOVER("Discover", Icons.Filled.Explore, "discover"),
    SOURCES("Sources", Icons.Filled.AutoStories, "sources"),
    STATS("Stats", Icons.Filled.BarChart, "stats"),
}

// ─── Bottom Navigation Bar ───────────────────────────────────────

@Composable
fun ForgeBottomNavBar(
    selected: BottomNavDestination,
    onSelect: (BottomNavDestination) -> Unit,
    modifier: Modifier = Modifier,
    inboxBadgeCount: Int = 0,
) {
    // K2 migration: project now on Compose BOM 2025.09.00 (Material3 1.4+),
    // so NavigationBarItem exposes the `indicator` slot — but the gold inset
    // border was already wired up here via a hand-rolled Row in Batch 1. The
    // upgrade lets us use the canonical Material3 NavigationBar now without
    // losing the gold accent. Keeping the hand-roll to preserve the existing
    // visual + accessibility (selectable + Role.Tab + 48dp floor).
    //
    // navigationBarsPadding: MainActivity's Scaffold zeroes contentWindowInsets,
    // so the chrome owns its own inset handling — mirroring ForgeTopAppBar's
    // statusBars handling. Without this the nav row clipped against the gesture
    // pill on phones with bottom system bars.
    //
    // inboxBadgeCount: UI UX Batch 3 — gold chip on Library destination when
    // there are unprocessed items in the debrid inbox. Wiring (lifting inbox
    // state to MainActivity) is a follow-up; the primitive is in place.
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Background.copy(alpha = 0.97f))
            .navigationBarsPadding()
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomNavDestination.entries.forEach { dest ->
            val isSelected = dest == selected
            ForgeBottomNavItem(
                destination = dest,
                isSelected = isSelected,
                onClick = { onSelect(dest) },
                badgeCount = if (dest == BottomNavDestination.LIBRARY) inboxBadgeCount else 0,
            )
        }
    }
}

@Composable
private fun ForgeBottomNavItem(
    destination: BottomNavDestination,
    isSelected: Boolean,
    onClick: () -> Unit,
    badgeCount: Int = 0,
) {
    val iconColor = if (isSelected) Primary else OnSurfaceVariant
    val textColor = if (isSelected) Primary else OnSurfaceVariant
    val pillModifier = Modifier
        .padding(horizontal = 6.dp, vertical = 4.dp)
        .heightIn(min = 48.dp)   // WCAG/Material 48dp tap-target floor
        .clip(RoundedCornerShape(20.dp))
        .background(if (isSelected) SurfaceContainerHighest else Color.Transparent)
        .then(
            if (isSelected) {
                // Gold inset border: 1.5dp at full Primary alpha, distinct from
                // the SurfaceContainerHighest pill so it reads as a gold outline.
                Modifier.border(
                    width = 1.5.dp,
                    color = Primary,
                    shape = RoundedCornerShape(20.dp),
                )
            } else {
                Modifier
            },
        )
        .selectable(
            selected = isSelected,
            onClick = onClick,
            role = Role.Tab,
        )
        .padding(horizontal = 14.dp, vertical = 8.dp)

    Column(
        modifier = pillModifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Box {
            Icon(
                imageVector = destination.icon,
                contentDescription = destination.label,
                tint = iconColor,
                modifier = Modifier.size(20.dp),
            )
            // UI UX Batch 3: gold chip on Library tab when there are unprocessed
            // inbox items. Positioned at the top-right of the icon container;
            // doesn't fight the gold inset border because it's outside the pill.
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-4).dp)
                        .defaultMinSize(minWidth = 16.dp, minHeight = 16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Primary)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (badgeCount > 99) "99+" else badgeCount.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.Black,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
        Text(
            text = destination.label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ─── Top App Bar ─────────────────────────────────────────────────

@Composable
fun ForgeTopAppBar(
    title: String,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSearchClick: (() -> Unit)? = null,
) {
    val density = LocalDensity.current
    val compactStatusBarPadding = with(density) {
        (WindowInsets.statusBars.getTop(this).toDp() - 12.dp).coerceAtLeast(0.dp)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Background.copy(alpha = 0.98f))
            .padding(start = 18.dp, top = compactStatusBarPadding, end = 18.dp, bottom = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )

        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (onSearchClick != null) {
                TopBarIconButton(
                    imageVector = Icons.Filled.Search,
                    contentDescription = "Search",
                    onClick = onSearchClick,
                )
            }

            TopBarIconButton(
                imageVector = Icons.Filled.Settings,
                contentDescription = "Settings",
                onClick = onSettingsClick,
            )
        }
    }
}

@Composable
private fun TopBarIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    TopBarIcon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun TopBarIcon(
    imageVector: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    background: Color = Color.Transparent,
) {
    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(32.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = OnSurface,
            modifier = Modifier.size(17.dp),
        )
    }
}

// ─── Toggle Card (TorBox Connection) ──────────────────────────────

@Composable
fun ToggleCard(
    icon: ImageVector,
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
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = Primary,
                modifier = Modifier.size(24.dp),
            )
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
                    .background(OnSurface),
            )
        }
    }
}

// ─── Provider Card ──────────────────────────────────────────────

@Composable
fun ProviderCard(
    icon: ImageVector,
    name: String,
    meta: String,
    status: ProviderStatus,
    onDeleteClick: () -> Unit,
    modifier: Modifier = Modifier,
    onRefreshClick: (() -> Unit)? = null,
    onTestClick: (() -> Unit)? = null,
    healthLabel: String? = null,
) {
    val metaColor = when (status) {
        ProviderStatus.ACTIVE -> Primary.copy(alpha = 0.8f)
        ProviderStatus.TESTING -> OnSurface.copy(alpha = 0.7f)
        ProviderStatus.WARNING -> PrimaryContainer
        ProviderStatus.ERROR -> MaterialTheme.colorScheme.error
        ProviderStatus.DISABLED -> OnSurface.copy(alpha = 0.65f)
    }
    val statusTint = when (status) {
        ProviderStatus.ACTIVE -> Primary
        ProviderStatus.TESTING -> OnSurfaceVariant
        ProviderStatus.WARNING -> PrimaryContainer
        ProviderStatus.ERROR -> MaterialTheme.colorScheme.error
        ProviderStatus.DISABLED -> OnSurfaceVariant
    }
    val statusIcon = when (status) {
        ProviderStatus.ACTIVE -> Icons.Filled.CheckCircle
        ProviderStatus.TESTING -> Icons.Filled.HourglassEmpty
        ProviderStatus.WARNING -> Icons.Filled.WarningAmber
        ProviderStatus.ERROR -> Icons.Filled.ErrorOutline
        ProviderStatus.DISABLED -> Icons.Filled.Stop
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
            Icon(
                imageVector = icon,
                contentDescription = name,
                tint = OnSurface,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (healthLabel != null) {
                    Spacer(Modifier.width(8.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(statusTint.copy(alpha = 0.12f))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = healthLabel,
                            tint = statusTint,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = healthLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = statusTint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall,
                color = metaColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (onTestClick != null) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(
                        enabled = status != ProviderStatus.TESTING,
                        onClick = onTestClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Science,
                    contentDescription = "Test source",
                    tint = if (status == ProviderStatus.TESTING) OnSurfaceVariant.copy(alpha = 0.5f) else OnSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        if (onRefreshClick != null) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(32.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onRefreshClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh",
                    tint = OnSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Box(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(onClick = onDeleteClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Delete",
                tint = OnSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

enum class ProviderStatus { ACTIVE, TESTING, WARNING, ERROR, DISABLED }

// ─── Mini Player ─────────────────────────────────────────────────

/** Visibility for the floating mini player bar above bottom nav / detail chrome. */
object MiniPlayerVisibility {
    fun shouldShow(isPlaying: Boolean, durationMs: Long): Boolean =
        isPlaying || durationMs > 0L
}

@Composable
fun MiniPlayer(
    title: String,
    subtitle: String,
    progressFraction: Float,   // 0f … 1f
    isPlaying: Boolean,
    onPlayPauseClick: () -> Unit,
    onReplay10Click: () -> Unit,
    onForward10Click: () -> Unit,
    modifier: Modifier = Modifier,
    trailingSubtitle: String? = null,
    coverUrl: String? = null,
    onClick: () -> Unit = {},
    onCloseClick: (() -> Unit)? = null,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .background(SurfaceContainerLow)
            .padding(4.dp),
    ) {
        Column {
            // Progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(SurfaceContainerHighest.copy(alpha = 0.8f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(Primary),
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
                    fallbackEmoji = "",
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurface.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (!trailingSubtitle.isNullOrBlank()) {
                            Text(
                                text = " · $trailingSubtitle",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurface.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Spacer(Modifier.width(8.dp))

                // Replay 10s
                MiniPlayerIconButton(
                    icon = Icons.Filled.Replay10,
                    contentDescription = "Replay 10s",
                    onClick = onReplay10Click,
                )

                Spacer(Modifier.width(4.dp))

                // Play / Pause
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(SurfaceContainerHighest)
                        .clickable(onClick = onPlayPauseClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Primary,
                        modifier = Modifier.size(24.dp),
                    )
                }

                Spacer(Modifier.width(4.dp))

                MiniPlayerIconButton(
                    icon = Icons.Filled.Forward10,
                    contentDescription = "Forward 10s",
                    onClick = onForward10Click,
                )

                if (onCloseClick != null) {
                    Spacer(Modifier.width(4.dp))
                    MiniPlayerIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = "Stop and close player",
                        onClick = onCloseClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(32.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = OnSurface,
            modifier = Modifier.size(20.dp),
        )
    }
}
