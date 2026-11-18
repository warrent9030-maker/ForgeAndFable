package com.forgeandfable.ui.screens.home

import com.forgeandfable.ui.components.DownloadStatusText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.download.DownloadQueueControlPolicy
import com.forgeandfable.domain.download.DownloadQueueItem
import com.forgeandfable.domain.download.DownloadQueueLevelAction
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.components.ForgeSectionHeader
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.ForgeAndFableTheme
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.WhiteOverlay10
import com.forgeandfable.ui.theme.WhiteOverlay5
import java.util.Calendar

/**
 * Home — activity overview only.
 *
 * Purpose: resume and glance (recently played / added / downloads).
 * Browse, shelves, and inbox live on the Library tab.
 *
 * The top recently-played entry is promoted out of the list into a hero card;
 * the remainder stay as compact rows underneath.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: LibraryViewModel,
    onNavigateToBookDetail: (Long) -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onNavigateToReader: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    // Each of these filters and sorts the whole library. They used to run inline
    // in composition, so a download-progress tick or a play/pause flip re-sorted
    // all three rails; now they only re-run when the list itself changes.
    val allItems = uiState.allItems
    val recentlyPlayed = remember(allItems) { allItems.recentlyPlayed(limit = 8) }
    val recentlyAdded = remember(allItems) { allItems.recentlyAdded(limit = 8) }
    val activeDownloads = remember(allItems) { allItems.activeDownloads(limit = 8) }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                HomeGreetingHeader(
                    onSearchClick = onNavigateToSearch,
                    onSettingsClick = onNavigateToSettings,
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
                    // Outside the empty branch: a finished restore fills the shelf and
                    // must still be able to say what came back and what did not.
                    LibraryBackupCard(
                        onOpenBackupSettings = onNavigateToSettings,
                        modifier = Modifier.padding(bottom = 12.dp),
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
                    } else {
                        HomeContinueSection(
                            items = recentlyPlayed,
                            onItemClick = { item -> viewModel.onItemTap(item, onNavigateToBookDetail) },
                            onPlayClick = { item -> viewModel.playItem(item) },
                            onReadClick = { item -> onNavigateToReader(item.id) },
                            streamStartingItemId = uiState.streamStartingItemId,
                        )

                        if (uiState.collections.isNotEmpty()) {
                            Spacer(Modifier.height(20.dp))
                            HomeShelfChips(
                                collections = uiState.collections,
                                onShelfClick = onNavigateToLibrary,
                            )
                        }

                        Spacer(Modifier.height(20.dp))

                        HomeRailSection(
                            title = "Recently added",
                            items = recentlyAdded,
                            emptyMessage = "New imports and downloads show up here.",
                            actionLabel = "See all",
                            onAction = onNavigateToLibrary,
                            onItemClick = { item -> viewModel.onItemTap(item, onNavigateToBookDetail) },
                        )

                        Spacer(Modifier.height(20.dp))

                        androidx.compose.material3.TextButton(onClick = onNavigateToDownloads) {
                            Text("See all downloads")
                        }
                        HomeActiveDownloadsSection(
                            items = activeDownloads,
                            onItemClick = { item -> onNavigateToBookDetail(item.id) },
                            onPause = viewModel::pauseDownload,
                            onResume = viewModel::resumeDownload,
                            onCancel = viewModel::cancelDownload,
                            onPauseAll = viewModel::pauseAllDownloads,
                            onResumeAll = viewModel::resumeAllDownloads,
                        )
                    }
                }
            }
        }
    }
}

// ─── Greeting header ─────────────────────────────────────────────

/**
 * Replaces the plain "Home" title with a time-of-day greeting and circular
 * actions. There is no stored user name, so the greeting stands alone rather
 * than inventing a profile field.
 */
@Composable
fun HomeGreetingHeader(
    onSearchClick: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    hourOfDay: Int = remember { Calendar.getInstance().get(Calendar.HOUR_OF_DAY) },
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Background)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(21.dp))
                .background(Brush.linearGradient(listOf(PrimaryContainer, SurfaceContainerHighest)))
                .border(1.dp, Primary.copy(alpha = 0.55f), RoundedCornerShape(21.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = OnPrimary,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = greetingForHour(hourOfDay),
                style = MaterialTheme.typography.labelSmall,
                color = OnSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Welcome back",
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        HomeCircleIconButton(Icons.Filled.Search, "Search", onSearchClick)
        Spacer(Modifier.width(8.dp))
        HomeCircleIconButton(Icons.Filled.Settings, "Settings", onSettingsClick)
    }
}

internal fun greetingForHour(hourOfDay: Int): String = when (hourOfDay) {
    in 0..4 -> "Good night"
    in 5..11 -> "Good morning"
    in 12..17 -> "Good afternoon"
    else -> "Good evening"
}

@Composable
private fun HomeCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(SurfaceContainerHigh)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = OnSurface, modifier = Modifier.size(18.dp))
    }
}

// ─── Continue listening ──────────────────────────────────────────

@Composable
fun HomeContinueSection(
    items: List<LibraryWithProgress>,
    onItemClick: (LibraryItemEntity) -> Unit,
    onPlayClick: (LibraryItemEntity) -> Unit = {},
    onReadClick: (LibraryItemEntity) -> Unit = {},
    streamStartingItemId: Long? = null,
) {
    if (items.isEmpty()) {
        ForgeSectionHeader("Continue")
        CompactEmptyHint("Open a book or audiobook and it will appear here.")
        return
    }

    // An ebook picks up in the reader, an audiobook plays; each item is decided on its own.
    fun open(item: LibraryItemEntity, kind: ContinueKind) =
        if (kind == ContinueKind.READ) onReadClick(item) else onItemClick(item)
    fun resume(item: LibraryItemEntity, kind: ContinueKind) =
        if (kind == ContinueKind.READ) onReadClick(item) else onPlayClick(item)

    val hero = items.first()
    val heroKind = ContinueCardPolicy.kindFor(hero.item)
    HomeContinueHeroCard(
        entry = hero,
        kind = heroKind,
        isStarting = streamStartingItemId == hero.item.id,
        onClick = { open(hero.item, heroKind) },
        onActionClick = { resume(hero.item, heroKind) },
    )

    val rest = items.drop(1)
    if (rest.isNotEmpty()) {
        val kinds = rest.map { ContinueCardPolicy.kindFor(it.item) }
        Spacer(Modifier.height(20.dp))
        ForgeSectionHeader(ContinueCardPolicy.recentSectionTitle(kinds))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            rest.zip(kinds).forEach { (entry, kind) ->
                RecentlyPlayedRow(
                    entry = entry,
                    kind = kind,
                    isStarting = streamStartingItemId == entry.item.id,
                    onClick = { open(entry.item, kind) },
                    onActionClick = { resume(entry.item, kind) },
                )
            }
        }
    }
}

@Composable
private fun HomeContinueHeroCard(
    entry: LibraryWithProgress,
    kind: ContinueKind,
    isStarting: Boolean,
    onClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val progress = (entry.progress?.progress ?: 0.0).toFloat().coerceIn(0f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(SurfaceContainerHighest, SurfaceContainerHigh, SurfaceContainerLow),
                ),
            )
            .background(Brush.horizontalGradient(listOf(Color.Transparent, Primary.copy(alpha = 0.10f))))
            .border(1.dp, Primary.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .padding(18.dp)
            .semantics { contentDescription = "Continue ${entry.item.title}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = entry.item.coverUrl,
            fallbackLabel = entry.item.title,
            modifier = Modifier
                .width(82.dp)
                .aspectRatio(0.68f)
                .clip(RoundedCornerShape(12.dp)),
        )

        Spacer(Modifier.width(16.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = ContinueCardPolicy.heading(kind),
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                entry.item.title,
                style = MaterialTheme.typography.titleMedium,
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

            Spacer(Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(PrimaryFixed, PrimaryContainer)))
                        .clickable(enabled = !isStarting, onClick = onActionClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        continueIcon(kind),
                        contentDescription = if (isStarting) "Starting" else ContinueCardPolicy.actionDescription(kind, entry.item.title),
                        tint = OnPrimary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Spacer(Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp)),
                        color = Primary,
                        trackColor = WhiteOverlay10,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${(progress * 100).toInt()}% complete",
                        style = MaterialTheme.typography.labelSmall,
                        color = OnSurfaceVariant,
                    )
                }
            }
        }
    }
}

// ─── Shelf chips ─────────────────────────────────────────────────

@Composable
fun HomeShelfChips(
    collections: List<CollectionEntity>,
    onShelfClick: () -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        items(collections.take(8), key = { it.id }) { collection ->
            Row(
                modifier = Modifier
                    .height(38.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(SurfaceContainerHigh)
                    .border(1.dp, WhiteOverlay5, RoundedCornerShape(999.dp))
                    .clickable(onClick = onShelfClick)
                    .padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    collection.name,
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ─── Rails & downloads ───────────────────────────────────────────

@Composable
fun HomeRailSection(
    title: String,
    items: List<LibraryWithProgress>,
    emptyMessage: String,
    onItemClick: (LibraryItemEntity) -> Unit,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    ForgeSectionHeader(title, actionLabel = actionLabel, onAction = onAction)
    if (items.isEmpty()) {
        CompactEmptyHint(emptyMessage)
        return
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        items(items, key = { it.item.id }) { entry ->
            // The card is not clipped as a whole: a rounded clip across the
            // text block shaves the first glyph off the last line. Only the
            // cover is clipped; the caption keeps square bounds.
            Column(
                modifier = Modifier
                    .width(118.dp)
                    .clickable { onItemClick(entry.item) }
                    .semantics { contentDescription = "Open ${entry.item.title}" },
            ) {
                Box {
                    ForgeCoverImage(
                        url = entry.item.coverUrl,
                        fallbackLabel = entry.item.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.68f)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                    val badge = railBadgeFor(entry)
                    if (badge != null) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(9.dp)
                                .size(22.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(Background.copy(alpha = 0.72f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(badge, contentDescription = null, tint = Primary, modifier = Modifier.size(12.dp))
                        }
                    }
                }
                Spacer(Modifier.height(9.dp))
                Text(
                    entry.item.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    entry.item.author.ifBlank { "Unknown author" },
                    style = MaterialTheme.typography.labelSmall,
                    color = OnSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Started titles show how they continue (read or play), queued ones a download badge; nothing otherwise. */
private fun railBadgeFor(entry: LibraryWithProgress): ImageVector? = when {
    (entry.progress?.progress ?: 0.0) > 0.0 -> continueIcon(ContinueCardPolicy.kindFor(entry.item))
    entry.item.downloadStatus in ActiveDownloadStatuses -> Icons.Filled.Download
    else -> null
}

private val ActiveDownloadStatuses = setOf(
    DownloadStatus.QUEUED,
    DownloadStatus.WAITING,
    DownloadStatus.READY,
    DownloadStatus.DOWNLOADING,
    DownloadStatus.PAUSED,
)

@Composable
fun HomeActiveDownloadsSection(
    items: List<LibraryWithProgress>,
    onItemClick: (LibraryItemEntity) -> Unit,
    onPause: (Long) -> Unit = {},
    onResume: (Long) -> Unit = {},
    onCancel: (Long) -> Unit = {},
    onPauseAll: () -> Unit = {},
    onResumeAll: () -> Unit = {},
) {
    val queueAction = DownloadQueueControlPolicy.queueLevelAction(
        items.map {
            DownloadQueueItem(
                mediaType = it.item.mediaType,
                status = it.item.downloadStatus,
                cancellationRequested = it.item.downloadCancellationRequested,
            )
        },
    )
    ForgeSectionHeader(
        title = "Downloads",
        actionLabel = when (queueAction) {
            DownloadQueueLevelAction.PAUSE_ALL -> "Pause all"
            DownloadQueueLevelAction.RESUME_ALL -> "Resume all"
            null -> null
        },
        onAction = when (queueAction) {
            DownloadQueueLevelAction.PAUSE_ALL -> onPauseAll
            DownloadQueueLevelAction.RESUME_ALL -> onResumeAll
            null -> null
        },
    )
    if (items.isEmpty()) {
        CompactEmptyHint("Downloads in progress will appear here.")
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        items.forEach { entry ->
            val percent = downloadPercentOrNull(entry.item)
            val canPause = DownloadQueueControlPolicy.canPause(
                mediaType = entry.item.mediaType,
                status = entry.item.downloadStatus,
                cancellationRequested = entry.item.downloadCancellationRequested,
            )
            val canResume = DownloadQueueControlPolicy.canResume(
                status = entry.item.downloadStatus,
                cancellationRequested = entry.item.downloadCancellationRequested,
            )
            val canCancel = DownloadQueueControlPolicy.canCancel(entry.item.downloadStatus)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(SurfaceContainerLow)
                    .border(1.dp, WhiteOverlay5, RoundedCornerShape(16.dp))
                    .padding(start = 11.dp, top = 11.dp, bottom = 11.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onItemClick(entry.item) },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ForgeCoverImage(
                        url = entry.item.coverUrl,
                        fallbackLabel = entry.item.title,
                        modifier = Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            entry.item.title,
                            style = MaterialTheme.typography.labelLarge,
                            color = OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        DownloadStatusText(entry.item)
                        if (percent != null) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { entry.item.downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = Primary,
                                trackColor = WhiteOverlay10,
                            )
                        }
                    }
                    if (percent != null) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "$percent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = Primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
                if (canPause) {
                    QueueIconButton(
                        icon = Icons.Filled.Pause,
                        contentDescription = "Pause ${entry.item.title}",
                        onClick = { onPause(entry.item.id) },
                    )
                } else if (canResume) {
                    QueueIconButton(
                        icon = Icons.Filled.PlayArrow,
                        contentDescription = "Resume ${entry.item.title}",
                        onClick = { onResume(entry.item.id) },
                    )
                }
                if (canCancel) {
                    QueueIconButton(
                        icon = Icons.Filled.Close,
                        contentDescription = "Cancel ${entry.item.title}",
                        onClick = { onCancel(entry.item.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = Primary,
            modifier = Modifier.size(22.dp),
        )
    }
}

@Composable
private fun RecentlyPlayedRow(
    entry: LibraryWithProgress,
    kind: ContinueKind,
    isStarting: Boolean,
    onClick: () -> Unit,
    onActionClick: () -> Unit,
) {
    val progress = (entry.progress?.progress ?: 0.0).toFloat().coerceIn(0f, 1f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp)
            .semantics { contentDescription = "Open ${entry.item.title}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = entry.item.coverUrl,
            fallbackLabel = entry.item.title,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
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
                .size(48.dp)
                .clip(RoundedCornerShape(24.dp))
                .clickable(enabled = !isStarting, onClick = onActionClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                continueIcon(kind),
                contentDescription = if (isStarting) "Starting" else ContinueCardPolicy.actionDescription(kind, entry.item.title),
                tint = if (isStarting) OnSurfaceVariant else Primary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

private fun continueIcon(kind: ContinueKind): ImageVector = when (kind) {
    ContinueKind.READ -> Icons.AutoMirrored.Filled.MenuBook
    ContinueKind.LISTEN -> Icons.Filled.PlayArrow
}

@Composable
private fun CompactEmptyHint(message: String) {
    Text(
        message,
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp),
    )
}

private fun downloadStatusLabel(status: DownloadStatus): String = when (status) {
    DownloadStatus.QUEUED -> "Queued"
    DownloadStatus.WAITING -> "Waiting"
    DownloadStatus.READY -> "Ready"
    DownloadStatus.DOWNLOADING -> "Downloading"
    DownloadStatus.PAUSED -> "Paused"
    else -> status.name.lowercase().replaceFirstChar { it.titlecase() }
}

@Preview(name = "Home empty sections", showBackground = true, backgroundColor = 0xFF0B0B0A)
@Composable
private fun HomeEmptySectionsPreview() {
    ForgeAndFableTheme {
        Column(
            Modifier
                .background(Background)
                .padding(20.dp),
        ) {
            HomeContinueSection(items = emptyList(), onItemClick = {})
            Spacer(Modifier.height(12.dp))
            HomeActiveDownloadsSection(items = emptyList(), onItemClick = {})
        }
    }
}

@Preview(name = "Home greeting header", showBackground = true, backgroundColor = 0xFF0B0B0A)
@Composable
private fun HomeGreetingHeaderPreview() {
    ForgeAndFableTheme {
        HomeGreetingHeader(onSearchClick = {}, onSettingsClick = {}, hourOfDay = 19)
    }
}
