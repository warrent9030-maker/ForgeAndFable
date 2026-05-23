package com.forgeandfable.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.model.LibrarySeriesDownloadBadgeKind
import com.forgeandfable.ui.model.LibrarySeriesDownloadBadgeState
import com.forgeandfable.ui.model.isDownloadedToDevice
import com.forgeandfable.ui.model.libraryGridDownloadBadgeLabel
import com.forgeandfable.ui.model.librarySeriesDownloadBadgeState
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.SurfaceVariant

@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onNavigateToBookDetail: (Long) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToSources: () -> Unit,
    onNavigateToStats: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToPlayer: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()
    var pendingDelete by remember { mutableStateOf<LibraryItemEntity?>(null) }
    var selectedSeries by remember { mutableStateOf<LibrarySeriesShelf?>(null) }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 80.dp),
        ) {
            // TopAppBar
            ForgeTopAppBar(
                title = "Forge & Fable",
                onSettingsClick = onNavigateToSettings,
                onSearchClick = onNavigateToSearch,
            )

            if (uiState.isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Loading library…", color = OnSurfaceVariant)
                }
                return@Column
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp),
            ) {
                Spacer(Modifier.height(16.dp))

                // ── Continue Reading (horizontal row) ──────────
                if (uiState.inProgressItems.isNotEmpty()) {
                    Text(
                        "ACTIVE ENGAGEMENTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = Primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Continue Reading",
                        style = MaterialTheme.typography.headlineMedium,
                        color = OnSurface,
                    )
                    Spacer(Modifier.height(14.dp))

                    uiState.inProgressItems.take(4).forEach { wp ->
                        ContinueReadingRow(
                            item = wp.item,
                            progress = wp.progress?.progress ?: 0.0,
                            onClick = { viewModel.playItem(wp.item) },
                            onRemove = { pendingDelete = wp.item },
                        )
                        Spacer(Modifier.height(8.dp))
                    }

                    Spacer(Modifier.height(28.dp))
                }

                // ── All Library Items ───────────────────────────
                Text(
                    "RECENT ADDITIONS",
                    style = MaterialTheme.typography.labelSmall,
                    color = Primary,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "My Library",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OnSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    uiState.librarySummaryLabel(),
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))

                if (uiState.libraryEntries.isEmpty()) {
                    Spacer(Modifier.height(24.dp))
                } else {
                    // 3-column grid
                    val columns = 3
                    val chunked = uiState.libraryEntries.chunked(columns)
                    chunked.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { entry ->
                                when (entry) {
                                    is LibraryDisplayEntry.Book -> {
                                        val wp = entry.item
                                        LibraryGridItem(
                                            item = wp.item,
                                            progress = wp.progress?.progress ?: 0.0,
                                            onClick = { viewModel.onItemTap(wp.item, onNavigateToBookDetail) },
                                            onRemove = { pendingDelete = wp.item },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                    is LibraryDisplayEntry.Series -> {
                                        SeriesGridItem(
                                            shelf = entry.shelf,
                                            onClick = { selectedSeries = entry.shelf },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            if (row.size < columns) {
                                repeat(columns - row.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }

                Spacer(Modifier.height(24.dp))

                TorBoxInboxSection(
                    uiState = uiState,
                    onAdd = viewModel::addTorrentToLibrary,
                )
            }
        }

        // ── Live MiniPlayer ──────────────────────────────────
        val playerState by viewModel.playerManager.playbackState.collectAsState()
        if (playerState.isPlaying || playerState.durationMs > 0L) {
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
                    onPlayPauseClick = { viewModel.togglePlayPause() },
                    onReplay10Click = { viewModel.previousChapter() },
                    onForward10Click = { viewModel.nextChapter() },
                    onClick = onNavigateToPlayer,
                )
            }
        }

        // Bottom nav
        ForgeBottomNavBar(
            selected = BottomNavDestination.LIBRARY,
            onSelect = { dest ->
                when (dest) {
                    BottomNavDestination.DISCOVER -> onNavigateToDiscover()
                    BottomNavDestination.SOURCES -> onNavigateToSources()
                    BottomNavDestination.STATS -> onNavigateToStats()
                    else -> { }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )

        pendingDelete?.let { item ->
            ConfirmDeleteDialog(
                item = item,
                onDismiss = { pendingDelete = null },
                onConfirm = {
                    viewModel.removeItem(item)
                    pendingDelete = null
                },
            )
        }

        selectedSeries?.let { shelf ->
            SeriesChooserDialog(
                shelf = shelf,
                onDismiss = { selectedSeries = null },
                onItemClick = { item ->
                    selectedSeries = null
                    viewModel.onItemTap(item, onNavigateToBookDetail)
                },
                onRemove = { item ->
                    selectedSeries = null
                    pendingDelete = item
                },
            )
        }
    }
}

@Composable
private fun SeriesChooserDialog(
    shelf: LibrarySeriesShelf,
    onItemClick: (LibraryItemEntity) -> Unit,
    onDismiss: () -> Unit,
    onRemove: (LibraryItemEntity) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    shelf.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${shelf.items.size} ${if (shelf.items.size == 1) "item" else "items"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
        },
        text = {
            Column {
                shelf.items.forEachIndexed { index, wp ->
                    SeriesChooserItem(
                        item = wp.item,
                        progress = wp.progress?.progress ?: 0.0,
                        onClick = { onItemClick(wp.item) },
                        onRemove = { onRemove(wp.item) },
                    )
                    if (index < shelf.items.lastIndex) {
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
        },
        confirmButton = {
            Text(
                "Close",
                color = Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        containerColor = SurfaceContainer,
        titleContentColor = OnSurface,
        textContentColor = OnSurfaceVariant,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SeriesChooserItem(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(SurfaceContainer)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onRemove,
                onLongClickLabel = "Remove from library",
            )
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackEmoji = "",
            fallbackLabel = item.title,
            modifier = Modifier.size(width = 42.dp, height = 56.dp),
            shape = RoundedCornerShape(2.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.author,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (progress > 0.0) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(SurfaceContainerHighest),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.toFloat())
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.dp))
                            .background(Primary),
                    )
                }
            }
        }
        item.seriesNumber?.let { seriesNumber ->
            Spacer(Modifier.width(8.dp))
            Text(
                "#${seriesNumber.formatSeriesNumberForLibrary()}",
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                maxLines = 1,
            )
        }
    }
}

private fun LibraryUiState.librarySummaryLabel(): String {
    val seriesCount = libraryEntries.count { it is LibraryDisplayEntry.Series }
    val itemLabel = "${items.size} ${if (items.size == 1) "item" else "items"}"
    return if (seriesCount == 0) {
        itemLabel
    } else {
        "$itemLabel · $seriesCount ${if (seriesCount == 1) "series" else "series"}"
    }
}

@Composable
private fun TorBoxInboxSection(
    uiState: LibraryUiState,
    onAdd: (TorBoxTorrent) -> Unit,
) {
    if (!uiState.torBoxInboxEnabled) return

    Text(
        "USER SOURCE INBOX",
        style = MaterialTheme.typography.labelSmall,
        color = Primary,
        fontWeight = FontWeight.Bold,
    )
    Spacer(Modifier.height(6.dp))
    Text(
        "TorBox Inbox",
        style = MaterialTheme.typography.headlineMedium,
        color = OnSurface,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "Book and audiobook torrents available to add to your library.",
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
    )
    Spacer(Modifier.height(12.dp))

    when {
        uiState.torBoxInboxLoading -> {
            Text(
                "Loading TorBox inbox...",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        uiState.torBoxInboxError != null -> {
            Text(
                uiState.torBoxInboxError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        uiState.torBoxInboxItems.isNotEmpty() -> {
            uiState.torBoxInboxItems.forEach { torrent ->
                TorBoxInboxRow(
                    torrent = torrent,
                    added = uiState.torBoxAddedItemId == "${torrent.id}",
                    onAdd = { onAdd(torrent) },
                )
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    Spacer(Modifier.height(24.dp))
}

@Composable
private fun TorBoxInboxRow(
    torrent: TorBoxTorrent,
    added: Boolean,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerLow)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                torrent.name,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (torrent.size != null) {
                Text(
                    formatSize(torrent.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (added) PrimaryContainer else SurfaceVariant)
                .clickable(enabled = !added, onClick = onAdd)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                if (added) "Added" else "Add",
                style = MaterialTheme.typography.labelMedium,
                color = if (added) SurfaceDim else OnSurface,
            )
        }
    }
}

private fun formatSize(bytes: Long?): String {
    if (bytes == null) return ""
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var size = bytes.toDouble()
    var unitIndex = 0
    while (size >= 1024 && unitIndex < units.size - 1) {
        size /= 1024
        unitIndex++
    }
    return "%.1f %s".format(size, units[unitIndex])
}

@Composable
private fun ConfirmDeleteDialog(
    item: LibraryItemEntity,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Remove from library?",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                item.title,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
            )
        },
        confirmButton = {
            Text(
                "Remove",
                color = Primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onConfirm)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        dismissButton = {
            Text(
                "Cancel",
                color = OnSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            )
        },
        containerColor = SurfaceContainer,
        titleContentColor = OnSurface,
        textContentColor = OnSurfaceVariant,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ContinueReadingRow(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(2.dp))
            .background(SurfaceContainerLow)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onRemove,
                onLongClickLabel = "Remove from library",
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackEmoji = "",
            fallbackLabel = item.title,
            modifier = Modifier.size(width = 48.dp, height = 64.dp),
            shape = RoundedCornerShape(2.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                item.author,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            // Progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(SurfaceContainerHighest),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.toFloat())
                        .height(4.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(Primary),
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                "${(progress * 100).toInt()}%",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
            )
        }
    }
}

private fun Double.formatSeriesNumberForLibrary(): String =
    if (this % 1.0 == 0.0) {
        toLong().toString()
    } else {
        toString().trimEnd('0').trimEnd('.')
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryGridItem(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onRemove,
            onLongClickLabel = "Remove from library",
        ),
    ) {
        Box {
            ForgeCoverImage(
                url = item.coverUrl,
                fallbackEmoji = "",
                fallbackLabel = item.title,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f),
                shape = RoundedCornerShape(2.dp),
            )
            if (progress > 0f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(SurfaceContainerHighest),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.toFloat())
                            .height(3.dp)
                            .background(Primary),
                    )
                }
            }
            LibraryDownloadIndicator(
                item = item,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            item.title,
            style = MaterialTheme.typography.labelMedium,
            color = OnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            item.author,
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SeriesGridItem(
    shelf: LibrarySeriesShelf,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val representative = shelf.items.first().item
    val secondBook = shelf.items.getOrNull(1)?.item
    val downloadBadgeState = shelf.items
        .map { it.item }
        .librarySeriesDownloadBadgeState()
    Column(
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
        ) {
            if (secondBook != null) {
                ForgeCoverImage(
                    url = secondBook.coverUrl,
                    fallbackEmoji = "",
                    fallbackLabel = secondBook.title,
                    modifier = Modifier
                        .matchParentSize()
                        .offset(x = 7.dp, y = 5.dp)
                        .alpha(0.82f),
                    shape = RoundedCornerShape(2.dp),
                )
            }
            ForgeCoverImage(
                url = representative.coverUrl,
                fallbackEmoji = "",
                fallbackLabel = representative.title,
                modifier = Modifier
                    .matchParentSize(),
                shape = RoundedCornerShape(2.dp),
            )
            if (secondBook == null) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(5.dp)
                        .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                        .background(SurfaceContainerHighest.copy(alpha = 0.45f)),
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(bottomStart = 2.dp, bottomEnd = 2.dp))
                        .background(SurfaceContainerHighest.copy(alpha = 0.45f)),
                )
            }
            Text(
                "Series",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Background.copy(alpha = 0.78f))
                    .padding(horizontal = 7.dp, vertical = 3.dp),
            )
            LibrarySeriesDownloadIndicator(
                state = downloadBadgeState,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            shelf.name,
            style = MaterialTheme.typography.labelMedium,
            color = OnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            "${shelf.items.size} ${if (shelf.items.size == 1) "book" else "books"}",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun LibrarySeriesDownloadIndicator(
    state: LibrarySeriesDownloadBadgeState,
    modifier: Modifier = Modifier,
) {
    val markerColor = when (state.kind) {
        LibrarySeriesDownloadBadgeKind.Downloaded -> Primary
        LibrarySeriesDownloadBadgeKind.Partial -> Primary
        LibrarySeriesDownloadBadgeKind.Downloading -> PrimaryContainer
        LibrarySeriesDownloadBadgeKind.Ready -> OnSurfaceVariant
        LibrarySeriesDownloadBadgeKind.Waiting -> SurfaceContainerHighest
        LibrarySeriesDownloadBadgeKind.Failed -> MaterialTheme.colorScheme.error
        LibrarySeriesDownloadBadgeKind.NotDownloaded -> OnSurfaceVariant
    }

    if (state.kind == LibrarySeriesDownloadBadgeKind.Partial) {
        Row(
            modifier = modifier
                .semantics {
                    contentDescription = state.label
                }
                .clip(RoundedCornerShape(8.dp))
                .background(Background.copy(alpha = 0.78f))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(markerColor),
            )
            Text(
                "${state.downloadedCount}/${state.totalCount}",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface,
            )
        }
        return
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = state.label
            }
            .size(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Background.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(markerColor),
        )
    }
}

@Composable
private fun LibraryDownloadIndicator(
    item: LibraryItemEntity,
    modifier: Modifier = Modifier,
) {
    val markerColor = when {
        item.isDownloadedToDevice() -> Primary
        item.downloadStatus == DownloadStatus.DOWNLOADING -> PrimaryContainer
        item.downloadStatus == DownloadStatus.READY -> OnSurfaceVariant
        item.downloadStatus == DownloadStatus.WAITING ||
            item.downloadStatus == DownloadStatus.QUEUED -> SurfaceContainerHighest
        item.downloadStatus == DownloadStatus.FAILED -> MaterialTheme.colorScheme.error
        else -> OnSurfaceVariant
    }

    Box(
        modifier = modifier
            .semantics {
                contentDescription = item.libraryGridDownloadBadgeLabel()
            }
            .size(14.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(Background.copy(alpha = 0.72f)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(markerColor),
        )
    }
}
