package com.forgeandfable.ui.screens.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.components.ForgeCircleIconButton
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.model.LibrarySeriesDownloadBadgeKind
import com.forgeandfable.ui.model.LibrarySeriesDownloadBadgeState
import com.forgeandfable.ui.model.isDownloadedToDevice
import com.forgeandfable.ui.model.libraryGridDownloadBadgeLabel
import com.forgeandfable.ui.model.librarySeriesDownloadBadgeState
import com.forgeandfable.domain.model.isSelected
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.PrimaryFixed
import com.forgeandfable.ui.theme.WhiteOverlay5
import com.forgeandfable.ui.theme.WhiteOverlay10

@Composable
internal fun ConfirmDeleteDialog(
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
internal fun ContinueReadingRow(
    item: LibraryItemEntity,
    progress: Double,
    isStarting: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    val onLongPress = rememberHapticLongClick(onRemove)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(18.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress,
                onLongClickLabel = "Remove from library",
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackEmoji = "",
            fallbackLabel = item.title,
            modifier = Modifier.size(width = 48.dp, height = 66.dp),
            shape = RoundedCornerShape(9.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Author and position share a line, as the mockup pairs them.
            Text(
                text = if (isStarting) {
                    "Starting…"
                } else {
                    "${item.author} · ${(progress * 100).toInt()}%"
                },
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(WhiteOverlay10),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.toFloat().coerceIn(0f, 1f))
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Brush.horizontalGradient(listOf(PrimaryContainer, PrimaryFixed))),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        // The tinted circular play affordance from the mockup. The row itself
        // already starts playback; this makes that legible rather than adding
        // a second action.
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(Primary.copy(alpha = 0.14f))
                .border(1.dp, Primary.copy(alpha = 0.4f), RoundedCornerShape(19.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (isStarting) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Primary,
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

internal fun Double.formatSeriesNumberForLibrary(): String =
    if (this % 1.0 == 0.0) {
        toLong().toString()
    } else {
        toString().trimEnd('0').trimEnd('.')
    }

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LibraryGridItem(
    item: LibraryItemEntity,
    progress: Double,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    seriesProgress: String? = null,
) {
    val onLongPress = rememberHapticLongClick(onLongClick)
    Column(
        modifier = modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongPress,
            onLongClickLabel = "Add to collection",
        ),
    ) {
        LibraryCoverWithProgress(
            item = item,
            progress = progress,
            seriesProgress = seriesProgress,
        )
        Spacer(Modifier.height(8.dp))
        // UI UX Batch 3: title truncation fix. Cover already carries the title
        // visually; the under-cover metadata becomes author + runtime/page count
        // + format chip. Always exactly two lines, regardless of title length.
        Text(
            item.author,
            style = MaterialTheme.typography.labelMedium,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 2.dp),
        ) {
            Text(
                text = LibraryItemMeta.durationLabel(item),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
            )
            Text(
                text = "·",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant.copy(alpha = 0.6f),
            )
            Icon(
                imageVector = if (item.mediaType == MediaType.AUDIOBOOK)
                    Icons.Filled.Headphones else Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = if (item.mediaType == MediaType.AUDIOBOOK)
                    "Audiobook" else "Ebook",
                tint = OnSurfaceVariant,
                modifier = Modifier.size(11.dp),
            )
            Text(
                text = if (item.mediaType == MediaType.AUDIOBOOK) "Audio" else "Ebook",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
internal fun LibraryCoverWithProgress(
    item: LibraryItemEntity,
    progress: Double,
    seriesProgress: String? = null,
    showBadges: Boolean = true,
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
        // UI UX Batch 3: standardised badge grammar.
        //   TL = source pill   (where the file came from)
        //   TR = format icon   (audiobook / ebook)
        //   BL = series chip   (only when item is in a series)
        //   BR = download state (was TL in Batch 2; moved to free TL for source)
        // Source is rendered above the format badge so the dot pattern reads
        // consistently; download sits in the lower-right opposite the source.
        // UI UX Batch 5: collapsed-shelf thumbnails suppress badges — at 60dp
        // the source pill wraps awkwardly and the format icon clips.
        if (showBadges) {
            LibrarySourceBadge(
                item = item,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp),
            )
            LibraryMediaTypeBadge(
                item = item,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp),
            )
        }
        if (seriesProgress != null) {
            LibrarySeriesBadge(
                text = seriesProgress,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 6.dp,
                        bottom = if (progress > 0f) 8.dp else 6.dp,
                    ),
            )
        }
        LibraryDownloadIndicator(
            item = item,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(
                    end = 6.dp,
                    bottom = if (progress > 0f) 8.dp else 6.dp,
                ),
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
    }
}

// UI UX Batch 3: series progress chip ("2/7" or "1 of 3"). Gold background so
// it pairs with the source dot colour but reads as a separate semantic (collection
// membership, not provenance).
@Composable
internal fun LibrarySeriesBadge(
    text: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(Primary.copy(alpha = 0.92f))
            .padding(horizontal = 7.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.Black,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
internal fun LibraryMediaTypeBadge(
    item: LibraryItemEntity,
    modifier: Modifier = Modifier,
) {
    val isAudio = item.mediaType == MediaType.AUDIOBOOK
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Background.copy(alpha = 0.76f),
        contentColor = OnSurface,
    ) {
        Icon(
            imageVector = if (isAudio) Icons.Filled.Headphones else Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = if (isAudio) "Audiobook" else "Ebook",
            modifier = Modifier
                .padding(4.dp)
                .size(13.dp),
            tint = OnSurface.copy(alpha = 0.82f),
        )
    }
}

// UI UX Batch 2: source provenance badge. Top-left position pairs with the
// download indicator below; media type stays top-right. Source = where the
// file came from (publisher/distributor), format (Headphones/MenuBook) = file type.
// Monochrome dot — colour-coding deferred (no new palette in Batch 2).
@Composable
internal fun LibrarySourceBadge(
    item: LibraryItemEntity,
    modifier: Modifier = Modifier,
) {
    val sourceLabel = when (item.source) {
        com.forgeandfable.domain.model.ContentSource.TORBOX -> "TorBox"
        com.forgeandfable.domain.model.ContentSource.REAL_DEBRID -> "Debrid"
        com.forgeandfable.domain.model.ContentSource.CUSTOM_SCRAPER -> "Custom"
        com.forgeandfable.domain.model.ContentSource.AUDIBLE -> "Audible"
        com.forgeandfable.domain.model.ContentSource.OPEN_LIBRARY -> "OpenLib"
        com.forgeandfable.domain.model.ContentSource.GOOGLE_BOOKS -> "Google"
        com.forgeandfable.domain.model.ContentSource.LOCAL -> "Local"
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = Background.copy(alpha = 0.76f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Primary),
            )
            Text(
                sourceLabel,
                style = MaterialTheme.typography.labelSmall,
                color = OnSurface,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
internal fun SeriesGridItem(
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
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurface.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun LibrarySeriesDownloadIndicator(
    state: LibrarySeriesDownloadBadgeState,
    modifier: Modifier = Modifier,
) {
    val markerColor = when (state.kind) {
        LibrarySeriesDownloadBadgeKind.Downloaded -> Primary
        LibrarySeriesDownloadBadgeKind.Partial -> Primary
        LibrarySeriesDownloadBadgeKind.Downloading -> PrimaryContainer
        LibrarySeriesDownloadBadgeKind.Paused -> PrimaryContainer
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
internal fun LibraryDownloadIndicator(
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

/**
 * Wraps a long-press action so it also fires a [HapticFeedbackType.LongPress] tick,
 * acknowledging the gesture the moment it registers.
 */

@Composable
internal fun rememberHapticLongClick(action: () -> Unit): () -> Unit {
    val haptics = LocalHapticFeedback.current
    return remember(action) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            action()
        }
    }
}

// UI UX Batch 3: small helper for under-cover metadata formatting. Audiobooks
// get "11h 42m", ebooks get page count. Fallback for missing data is "—".
internal object LibraryItemMeta {
    fun durationLabel(item: LibraryItemEntity): String {
        if (item.mediaType == MediaType.AUDIOBOOK) {
            val totalMinutes = item.durationMs / 60_000L
            if (totalMinutes <= 0L) return "—"
            val hours = totalMinutes / 60L
            val minutes = totalMinutes % 60L
            return when {
                hours <= 0L -> "${minutes}m"
                minutes == 0L -> "${hours}h"
                else -> "${hours}h ${minutes}m"
            }
        }
        val pages = item.pageCount
        return when {
            pages <= 0 -> "—"
            pages == 1 -> "1 page"
            else -> "$pages pages"
        }
    }
}

@Composable
internal fun LibraryFinishedFilterRow(
    selected: LibraryFinishedFilter,
    onSelect: (LibraryFinishedFilter) -> Unit,
) {
    // Wraps rather than dividing the width three ways: equal weights squeezed
    // "In progress" to an ellipsis on a narrow phone.
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        LibraryFinishedFilter.entries.forEach { filter ->
            LibraryChip(
                label = filter.label,
                selected = selected == filter,
                accessibilityLabel = "Show ${filter.label.lowercase()} library items",
                onClick = { onSelect(filter) },
            )
        }
    }
}

/** Chip treatment shared with the Home and Player passes. */
@Composable
internal fun LibraryChip(
    label: String,
    selected: Boolean,
    accessibilityLabel: String = label,
    compact: Boolean = false,
    trailing: @Composable (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val contentColor = if (selected) Primary else OnSurfaceVariant
    Box(
        modifier = Modifier
            .height(48.dp)
            .semantics { contentDescription = accessibilityLabel }
            .clickable(onClickLabel = accessibilityLabel, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(if (selected) Primary.copy(alpha = 0.14f) else SurfaceContainerHigh)
                .border(
                    1.dp,
                    if (selected) Primary.copy(alpha = 0.45f) else WhiteOverlay5,
                    RoundedCornerShape(18.dp),
                )
                .padding(horizontal = if (compact) 10.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                text = label,
                style = if (compact) {
                    MaterialTheme.typography.labelMedium
                } else {
                    MaterialTheme.typography.labelLarge
                },
                color = contentColor,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            trailing?.invoke()
        }
    }
}

@Composable
internal fun LibraryHeader(
    importEnabled: Boolean,
    onImportClick: () -> Unit,
    onPeopleClick: () -> Unit,
    onSettingsClick: () -> Unit,
) {
    val density = LocalDensity.current
    val compactStatusBarPadding = with(density) {
        (WindowInsets.statusBars.getTop(this).toDp() - 12.dp).coerceAtLeast(0.dp)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = compactStatusBarPadding, end = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Library",
            style = MaterialTheme.typography.headlineMedium,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // The search field on Browse is the one library search; this slot
        // holds Import, which used to be a full-width button in the page.
        ForgeCircleIconButton(
            icon = Icons.Filled.Add,
            contentDescription = "Import files",
            onClick = { if (importEnabled) onImportClick() },
        )
        ForgeCircleIconButton(
            icon = Icons.Filled.People,
            contentDescription = "Browse authors and narrators",
            onClick = onPeopleClick,
        )
        ForgeCircleIconButton(
            icon = Icons.Filled.Settings,
            contentDescription = "Settings",
            onClick = onSettingsClick,
        )
    }
}

// Library tabs — Browse / Reading / Shelves / Inbox.
// Home overview lives on the dedicated Home bottom-nav destination.
internal enum class LibraryTab { Grid, Reading, Shelves, Inbox }

@Composable
internal fun LibrarySegmentedTabs(
    selected: LibraryTab,
    onSelect: (LibraryTab) -> Unit,
    gridCount: Int,
    continueCount: Int,
    shelfCount: Int,
    inboxCount: Int,
) {
    // Chips rather than four weighted segments. At 360dp the segmented control
    // gave each tab ~80dp, which "Shelves" plus its count could not fill
    // without ellipsing; as chips they size to their content and wrap.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        LibraryTab.entries.forEach { tab ->
            val isSelected = tab == selected
            val (label, count) = when (tab) {
                LibraryTab.Grid -> "Browse" to gridCount
                LibraryTab.Reading -> "Reading" to continueCount
                LibraryTab.Shelves -> "Shelves" to shelfCount
                LibraryTab.Inbox -> "Inbox" to inboxCount
            }
            LibraryChip(
                label = label,
                selected = isSelected,
                accessibilityLabel = "$label, $count ${if (count == 1) "item" else "items"}",
                compact = true,
                onClick = { onSelect(tab) },
                trailing = {
                    Text(
                        "$count",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) Primary else OnSurfaceVariant,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isSelected) Primary.copy(alpha = 0.18f) else SurfaceContainerHighest,
                            )
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                },
            )
        }
    }
}
