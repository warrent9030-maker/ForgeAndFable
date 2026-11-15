package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Replay30
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Forward30
import com.forgeandfable.domain.player.PlaybackControlPolicy
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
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
    accentColor: Color = Primary,
    contentColor: Color = OnSurface,
    secondaryContentColor: Color = OnSurfaceVariant,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 32.dp, horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = contentColor, fontWeight = FontWeight.Bold)
        Text(
            subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = secondaryContentColor,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            // Matches the restyled primary action: 16dp radius and the brass
            // gradient, rather than the old flat 8dp container.
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.Transparent,
                    contentColor = OnPrimary,
                ),
                shape = RoundedCornerShape(16.dp),
                elevation = null,
                contentPadding = PaddingValues(horizontal = 28.dp, vertical = 14.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.linearGradient(listOf(PrimaryFixed, PrimaryContainer))),
            ) {
                Text(
                    actionLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
fun ForgeErrorState(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    accentColor: Color = Primary,
    contentColor: Color = OnSurface,
    secondaryContentColor: Color = OnSurfaceVariant,
) {
    ForgeEmptyState(
        icon = Icons.Filled.ErrorOutline,
        title = "Something went wrong",
        subtitle = message,
        actionLabel = if (onRetry != null) "Retry" else null,
        onAction = onRetry,
        modifier = modifier,
        accentColor = accentColor,
        contentColor = contentColor,
        secondaryContentColor = secondaryContentColor,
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
    HOME("Home", Icons.Filled.Home, "home"),
    LIBRARY("Library", Icons.AutoMirrored.Filled.LibraryBooks, "library"),
    DISCOVER("Discover", Icons.Filled.Explore, "discover"),
    SOURCES("Sources", Icons.Filled.AutoStories, "sources"),
}

// ─── Bottom Navigation Bar ───────────────────────────────────────

@Composable
fun ForgeBottomNavBar(
    selected: BottomNavDestination,
    onSelect: (BottomNavDestination) -> Unit,
    modifier: Modifier = Modifier,
    inboxBadgeCount: Int = 0,
) {
    // Floating pill: the bar no longer spans the full width, it sits inset over
    // the content with a scrim fading up so scrolled items don't collide with it.
    // Selected state is a tinted capsule behind the icon.
    //
    // navigationBarsPadding: MainActivity's Scaffold zeroes contentWindowInsets,
    // so the chrome owns its own inset handling — mirroring ForgeTopAppBar's
    // statusBars handling.
    //
    // inboxBadgeCount: chip on Library when debrid inbox has pending items.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    listOf(Color.Transparent, Background.copy(alpha = 0.92f), Background),
                ),
            )
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(NavPillHeight)
                .clip(RoundedCornerShape(NavPillRadius))
                .background(SurfaceContainer.copy(alpha = 0.94f))
                .border(1.dp, WhiteOverlay10, RoundedCornerShape(NavPillRadius)),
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
}

private val NavPillHeight = 64.dp
private val NavPillRadius = 26.dp

/** Bottom bar on phones; a side rail once the window is wide enough to spare the width. */
object NavigationLayout {
    const val RAIL_MIN_WIDTH_DP = 600

    fun useRail(windowWidthDp: Int): Boolean = windowWidthDp >= RAIL_MIN_WIDTH_DP
}

/** [ForgeBottomNavBar]'s destinations as a vertical rail, for wide windows. */
@Composable
fun ForgeNavigationRail(
    selected: BottomNavDestination,
    onSelect: (BottomNavDestination) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(SurfaceContainer.copy(alpha = 0.94f))
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BottomNavDestination.entries.forEach { dest ->
            ForgeBottomNavItem(
                destination = dest,
                isSelected = dest == selected,
                onClick = { onSelect(dest) },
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
    val contentColor = if (isSelected) Primary else OnSurfaceVariant
    Column(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(18.dp))
            .selectable(
                selected = isSelected,
                onClick = onClick,
                role = Role.Tab,
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(28.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (isSelected) Primary.copy(alpha = 0.13f) else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = destination.icon,
                contentDescription = destination.label,
                tint = contentColor,
                modifier = Modifier.size(21.dp),
            )
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-4).dp, y = 1.dp)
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
            color = contentColor,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ─── Section Header (serif, shared across restyled screens) ──────

@Composable
fun ForgeSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            // headlineSmall is 20sp, which shouted next to the rails. 18/24
            // keeps the Literata voice without dominating the section.
            style = MaterialTheme.typography.headlineSmall.copy(
                fontSize = 18.sp,
                lineHeight = 24.sp,
            ),
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

// ─── Circular icon button (shared chrome affordance) ─────────────

/**
 * The round chrome button used by the restyled screens' headers.
 *
 * 44dp so the touch target stands on its own without
 * [minimumInteractiveComponentSize] padding the layout out.
 */
@Composable
fun ForgeCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = OnSurface,
    background: Color = SurfaceContainerHigh,
) {
    Box(
        modifier = modifier
            .size(44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(background)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(22.dp))
            .clickable(onClickLabel = contentDescription, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(19.dp),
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
    fun shouldShow(isPlaying: Boolean, durationMs: Long, hasTitle: Boolean = false): Boolean =
        isPlaying || durationMs > 0L || hasTitle

    /** Below this width the skip buttons give way so the title and subtitle stay readable. */
    val COMPACT_WIDTH = 360.dp

    /**
     * One line, time left first: the ellipsis then cuts the chapter name, never
     * the time, and there is no separator left dangling when either is missing.
     */
    fun subtitleLine(subtitle: String, trailingSubtitle: String?, statusMessage: String?): String {
        statusMessage?.takeIf { it.isNotBlank() }?.let { return it }
        return listOf(trailingSubtitle.orEmpty(), subtitle)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(" · ")
    }
}

@Composable
fun MiniPlayer(
    title: String,
    subtitle: String,
    progressFraction: Float,   // 0f … 1f
    isPlaying: Boolean,
    onPlayPauseClick: () -> Unit,
    onReplayClick: () -> Unit,
    onForwardClick: () -> Unit,
    modifier: Modifier = Modifier,
    rewindSeconds: Int = PlaybackControlPolicy.DEFAULT_SECONDS,
    forwardSeconds: Int = PlaybackControlPolicy.DEFAULT_SECONDS,
    statusMessage: String? = null,
    trailingSubtitle: String? = null,
    coverUrl: String? = null,
    onClick: () -> Unit = {},
    onCloseClick: (() -> Unit)? = null,
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .background(SurfaceContainer),
    ) {
        val compact = maxWidth < MiniPlayerVisibility.COMPACT_WIDTH
        Column {
            // Progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(SurfaceContainerHighest.copy(alpha = 0.8f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(Primary),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Cover image (or fallback placeholder)
                ForgeCoverImage(
                    url = coverUrl,
                    fallbackEmoji = "",
                    fallbackLabel = title,
                    modifier = Modifier.size(44.dp),
                    shape = RoundedCornerShape(6.dp),
                )

                Spacer(Modifier.width(10.dp))

                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.labelLarge,
                        color = OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val line = MiniPlayerVisibility.subtitleLine(subtitle, trailingSubtitle, statusMessage)
                    if (line.isNotEmpty()) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurface.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.width(4.dp))

                if (!compact) {
                    MiniPlayerIconButton(
                        icon = MiniPlayerSeekIcons.replay(rewindSeconds),
                        contentDescription = PlaybackControlPolicy.accessibilityLabel("Replay", rewindSeconds),
                        onClick = onReplayClick,
                    )

                    Spacer(Modifier.width(2.dp))
                }

                // Play / Pause
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Primary)
                        .clickable(onClick = onPlayPauseClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = OnPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                if (!compact) {
                    Spacer(Modifier.width(2.dp))

                    MiniPlayerIconButton(
                        icon = MiniPlayerSeekIcons.forward(forwardSeconds),
                        contentDescription = PlaybackControlPolicy.accessibilityLabel("Forward", forwardSeconds),
                        onClick = onForwardClick,
                    )
                }

                if (onCloseClick != null) {
                    Spacer(Modifier.width(2.dp))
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

/**
 * The numbered skip icons only exist for some intervals. For the rest fall
 * back to the plain circular arrow rather than show a number that is not the
 * interval the button actually skips by.
 */
private object MiniPlayerSeekIcons {
    fun replay(seconds: Int): ImageVector = when (PlaybackControlPolicy.validSeconds(seconds)) {
        10 -> Icons.Filled.Replay10
        30 -> Icons.Filled.Replay30
        else -> Icons.AutoMirrored.Filled.RotateLeft
    }

    fun forward(seconds: Int): ImageVector = when (PlaybackControlPolicy.validSeconds(seconds)) {
        10 -> Icons.Filled.Forward10
        30 -> Icons.Filled.Forward30
        else -> Icons.AutoMirrored.Filled.RotateRight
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
