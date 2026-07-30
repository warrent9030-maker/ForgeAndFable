package com.forgeandfable.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.ForgeAndFableTheme
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow

/**
 * Home — activity overview only.
 *
 * Purpose: resume and glance (recently played / added / downloads).
 * Browse, shelves, and inbox live on the Library tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: LibraryViewModel,
    onNavigateToBookDetail: (Long) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToLibrary: () -> Unit,
    onNavigateToPeople: () -> Unit,
    onNavigateToDiscover: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                ForgeTopAppBar(
                    title = "Home",
                    onSettingsClick = onNavigateToSettings,
                    onSearchClick = onNavigateToSearch,
                )

                if (uiState.isLoading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Loading…", color = OnSurfaceVariant)
                    }
                    return@Column
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                ) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Pick up where you left off",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HomeQuickLink(
                            icon = Icons.AutoMirrored.Filled.LibraryBooks,
                            label = "Library",
                            onClick = onNavigateToLibrary,
                            modifier = Modifier.weight(1f),
                        )
                        HomeQuickLink(
                            icon = Icons.Filled.Group,
                            label = "People",
                            onClick = onNavigateToPeople,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    HomeRecentlyPlayedSection(
                        items = uiState.allItems.recentlyPlayed(limit = 8),
                        onItemClick = { item -> viewModel.onItemTap(item, onNavigateToBookDetail) },
                        onPlayClick = { item -> viewModel.playItem(item) },
                        streamStartingItemId = uiState.streamStartingItemId,
                    )

                    Spacer(Modifier.height(16.dp))

                    HomeRailSection(
                        title = "Recently Added",
                        items = uiState.allItems.recentlyAdded(limit = 8),
                        emptyMessage = "New imports and downloads show up here.",
                        onItemClick = { item -> viewModel.onItemTap(item, onNavigateToBookDetail) },
                    )

                    Spacer(Modifier.height(16.dp))

                    HomeActiveDownloadsSection(
                        items = uiState.allItems.activeDownloads(limit = 8),
                        onItemClick = { item -> viewModel.onItemTap(item, onNavigateToBookDetail) },
                    )

                    if (uiState.allItems.isEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        ForgeEmptyState(
                            icon = Icons.AutoMirrored.Filled.MenuBook,
                            title = "Your shelf is empty",
                            subtitle = "Import a title or browse Discover to start building your library.",
                            actionLabel = "Browse Discover",
                            onAction = onNavigateToDiscover,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeQuickLink(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { contentDescription = label },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, contentDescription = null, tint = Primary, modifier = Modifier.size(18.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = OnSurface)
    }
}

@Composable
fun HomeRecentlyPlayedSection(
    items: List<LibraryWithProgress>,
    onItemClick: (LibraryItemEntity) -> Unit,
    onPlayClick: (LibraryItemEntity) -> Unit = {},
    streamStartingItemId: Long? = null,
) {
    SectionHeader("Recently Played")
    if (items.isEmpty()) {
        CompactEmptyHint("Open a book or audiobook and it will appear here.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { entry ->
            RecentlyPlayedRow(
                entry = entry,
                isStarting = streamStartingItemId == entry.item.id,
                onClick = { onItemClick(entry.item) },
                onPlayClick = { onPlayClick(entry.item) },
            )
        }
    }
}

@Composable
fun HomeRailSection(
    title: String,
    items: List<LibraryWithProgress>,
    emptyMessage: String,
    onItemClick: (LibraryItemEntity) -> Unit,
) {
    SectionHeader(title)
    if (items.isEmpty()) {
        CompactEmptyHint(emptyMessage)
        return
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(items, key = { it.item.id }) { entry ->
            Column(
                modifier = Modifier
                    .width(96.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onItemClick(entry.item) }
                    .semantics { contentDescription = "Open ${entry.item.title}" },
            ) {
                ForgeCoverImage(
                    url = entry.item.coverUrl,
                    fallbackLabel = entry.item.title,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.68f)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    entry.item.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun HomeActiveDownloadsSection(
    items: List<LibraryWithProgress>,
    onItemClick: (LibraryItemEntity) -> Unit,
) {
    SectionHeader("Active Downloads")
    if (items.isEmpty()) {
        CompactEmptyHint("Downloads in progress will appear here.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SurfaceContainerLow)
                    .clickable { onItemClick(entry.item) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ForgeCoverImage(
                    url = entry.item.coverUrl,
                    fallbackLabel = entry.item.title,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        entry.item.title,
                        style = MaterialTheme.typography.labelLarge,
                        color = OnSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        downloadStatusLabel(entry.item.downloadStatus),
                        style = MaterialTheme.typography.labelSmall,
                        color = Primary,
                    )
                }
                Icon(
                    Icons.Filled.Download,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun RecentlyPlayedRow(
    entry: LibraryWithProgress,
    isStarting: Boolean,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
) {
    val progress = (entry.progress?.progress ?: 0.0).toFloat().coerceIn(0f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(10.dp)
            .semantics { contentDescription = "Open ${entry.item.title}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = entry.item.coverUrl,
            fallbackLabel = entry.item.title,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                entry.item.title,
                style = MaterialTheme.typography.titleSmall,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                entry.item.author.ifBlank { "Unknown author" },
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (progress > 0f) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = Primary,
                    trackColor = SurfaceContainerHighest,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(SurfaceContainer)
                .clickable(enabled = !isStarting, onClick = onPlayClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.PlayArrow,
                contentDescription = if (isStarting) "Starting" else "Play ${entry.item.title}",
                tint = Primary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = OnSurface,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
private fun CompactEmptyHint(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerLow.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    )
}

private fun downloadStatusLabel(status: DownloadStatus): String = when (status) {
    DownloadStatus.QUEUED -> "Queued"
    DownloadStatus.WAITING -> "Waiting"
    DownloadStatus.READY -> "Ready"
    DownloadStatus.DOWNLOADING -> "Downloading"
    else -> status.name.lowercase().replaceFirstChar { it.titlecase() }
}

@Preview(name = "Home empty recently played", showBackground = true, backgroundColor = 0xFF0B0B0A)
@Composable
private fun HomeRecentlyPlayedEmptyPreview() {
    ForgeAndFableTheme {
        androidx.compose.foundation.layout.Column(
            Modifier
                .background(Background)
                .padding(16.dp),
        ) {
            HomeRecentlyPlayedSection(items = emptyList(), onItemClick = {})
            Spacer(Modifier.height(12.dp))
            HomeActiveDownloadsSection(items = emptyList(), onItemClick = {})
        }
    }
}
