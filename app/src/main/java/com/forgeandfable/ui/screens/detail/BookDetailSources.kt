package com.forgeandfable.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.ui.model.downloadStateLabel
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.Warning
import com.forgeandfable.ui.theme.WhiteOverlay5
import java.io.File

@Composable
internal fun SourceResultCard(
    target: LibraryItemEntity?,
    source: SourceResult,
    excludedCandidate: LibraryItemEntity?,
    addingSourceId: String?,
    resolvingSourceId: String?,
    preference: AudiobookDeliveryPreference,
    torBoxEnabled: Boolean,
    realDebridEnabled: Boolean,
    onStream: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
) {
    // Dedupe upstream results before any display logic. Custom scraper providers
    // (Forge & Fable Best Search in particular) return up to 500 results per
    // query, often with the same book indexed under several slightly-different
    // titles, casings, or source labels. Without deduplication users see 5+
    // near-identical rows.
    val dedupedItems = SourceResultDeduper.dedupe(source.items).filterNot { item ->
        excludedCandidate?.let { item.matchesSource(it) } == true
    }
    if (!SourceSearchProgress.shouldShowCard(source, visibleItemCount = dedupedItems.size)) return
    val lowConfidenceItems = if (target == null) {
        emptyList()
    } else {
        dedupedItems.filter { SourceTrustMapper.score(target, it) < SOURCE_MEDIUM_CONFIDENCE_SCORE }
    }
    val primaryItems = dedupedItems - lowConfidenceItems.toSet()
    val showAlternatives = remember(source.scraperName, dedupedItems.size) { mutableStateOf(false) }
    val visiblePrimaryItems = if (showAlternatives.value) primaryItems else primaryItems.take(1)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        // Header: scraper name + status
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = source.scraperName,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
            )
            if (source.isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = Primary,
                )
            } else {
                Text(
                    text = if (source.error != null) "Error" else "${dedupedItems.size} results",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (source.error != null) Error else Primary,
                    maxLines = 1,
                    textAlign = TextAlign.End,
                )
            }
        }

        if (source.isLoading) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Searching…",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        } else if (source.error != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = SourceErrorPresenter.safePrimaryMessage(raw = source.error, fallback = source.error),
                style = MaterialTheme.typography.bodySmall,
                color = Error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        visiblePrimaryItems.forEach { item ->
            SourceItemRow(
                target = target,
                source = source,
                item = item,
                isAdding = addingSourceId == item.sourceId,
                resolvingSourceId = resolvingSourceId,
                preference = preference,
                torBoxEnabled = torBoxEnabled,
                realDebridEnabled = realDebridEnabled,
                onStream = onStream,
                onDownload = onDownload,
            )
        }

        if (primaryItems.size > visiblePrimaryItems.size) {
            TextButton(onClick = { showAlternatives.value = true }) {
                Text("Choose another version (${primaryItems.size - visiblePrimaryItems.size} more)")
            }
        }

        if (lowConfidenceItems.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = "More results",
                style = MaterialTheme.typography.labelSmall,
                color = OnSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
            lowConfidenceItems.forEach { item ->
                SourceItemRow(
                    target = target,
                    source = source,
                    item = item,
                isAdding = addingSourceId == item.sourceId,
                resolvingSourceId = resolvingSourceId,
                preference = preference,
                torBoxEnabled = torBoxEnabled,
                realDebridEnabled = realDebridEnabled,
                onStream = onStream,
                onDownload = onDownload,
                )
            }
        }
    }
}

@Composable
internal fun RecommendedSourceCard(
    target: LibraryItemEntity?,
    recommendation: SourceRecommendation,
    isAdding: Boolean,
    resolvingSourceId: String?,
    preference: AudiobookDeliveryPreference,
    torBoxEnabled: Boolean,
    realDebridEnabled: Boolean,
    onStreamRecommended: () -> Unit,
    onStreamExact: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
) {
    // Gold-bordered rather than gold-filled: the fill competed with the primary
    // action once that became a gradient.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, Primary.copy(alpha = 0.28f), RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Text(
            text = "RECOMMENDED",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
            color = Primary,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${recommendation.confidence} • ${recommendation.source.scraperName}",
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Why this version: ${recommendation.summary}",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        SourceItemRow(
            target = target,
            source = recommendation.source,
            item = recommendation.candidate,
            isAdding = isAdding,
            resolvingSourceId = resolvingSourceId,
            preference = preference,
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
            onStream = onStreamExact,
            onDownload = onDownload,
            onPrimaryStream = onStreamRecommended,
        )
    }
}

@Composable
internal fun SourceItemRow(
    target: LibraryItemEntity?,
    source: SourceResult,
    item: LibraryItemEntity,
    isAdding: Boolean,
    resolvingSourceId: String?,
    preference: AudiobookDeliveryPreference,
    torBoxEnabled: Boolean,
    realDebridEnabled: Boolean,
    onStream: (LibraryItemEntity) -> Unit,
    onDownload: (LibraryItemEntity) -> Unit,
    onPrimaryStream: (() -> Unit)? = null,
) {
    val trustScore = target?.let { SourceTrustMapper.score(it, item) }
    val trustLabel = trustScore?.let(SourceTrustMapper::confidenceLabel) ?: "Source available"
    val trustWarning = trustScore
        ?.takeIf { it < SOURCE_MEDIUM_CONFIDENCE_SCORE }
        ?.let { "Check the title and author before downloading." }

    Spacer(Modifier.height(9.dp))
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(13.dp))
            .background(SurfaceContainerHigh)
            .padding(13.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(
                text = sourcePrimaryLine(item),
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurface,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            SourceTrustLabels(
                trustLabel = trustLabel,
                stateLabel = item.downloadStateLabel(),
            )
            sourceDetailLines(item, source.scraperName).forEach { line ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            trustWarning?.let { warning ->
                Spacer(Modifier.height(3.dp))
                Text(
                    text = warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = Warning,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val actions = AudiobookSourceActionPolicy.resolve(
            preference = preference,
            source = item,
            resolvingSourceId = resolvingSourceId,
            torBoxEnabled = torBoxEnabled,
            realDebridEnabled = realDebridEnabled,
        )
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val streamClick = onPrimaryStream ?: { onStream(item) }
            val orderedActions = when {
                item.mediaType != MediaType.AUDIOBOOK -> listOf(AudiobookPrimarySourceAction.DOWNLOAD)
                actions.primaryAction == AudiobookPrimarySourceAction.STREAM -> listOf(
                    AudiobookPrimarySourceAction.STREAM,
                    AudiobookPrimarySourceAction.DOWNLOAD,
                )
                else -> listOf(
                    AudiobookPrimarySourceAction.DOWNLOAD,
                    AudiobookPrimarySourceAction.STREAM,
                )
            }
            orderedActions.forEach { action ->
                when (action) {
                    AudiobookPrimarySourceAction.STREAM -> ActionButton(
                        label = if (resolvingSourceId == AudiobookSourceOperationIdentity.key(item)) "Resolving" else "Stream",
                        enabled = actions.streamEnabled,
                        onClick = streamClick,
                    )
                    AudiobookPrimarySourceAction.DOWNLOAD -> ActionButton(
                        label = DownloadSourcePolicy.actionLabel(
                            item = item,
                            isAdding = isAdding,
                            torBoxEnabled = torBoxEnabled,
                            realDebridEnabled = realDebridEnabled,
                        ),
                        enabled = !isAdding && actions.downloadEnabled &&
                            item.downloadStatus !in inactiveDownloadStatuses &&
                            item.downloadStatus != DownloadStatus.DOWNLOADED,
                        onClick = { onDownload(item) },
                    )
                }
            }
        }
    }
}

internal fun LibraryItemEntity.matchesSource(other: LibraryItemEntity): Boolean =
    (sourceId.isNotBlank() && sourceId == other.sourceId) ||
        (remoteUrl.isNullOrBlank().not() && remoteUrl == other.remoteUrl)

/**
 * Confidence reads as a coloured dot and label, with the download state trailing
 * it in the muted tone. The colours are the existing ones — gold, amber, red.
 */

@Composable
internal fun SourceTrustLabels(
    trustLabel: String,
    stateLabel: String,
) {
    val trustColor = when (trustLabel) {
        "High confidence" -> Primary
        "Medium confidence" -> Warning
        "Low confidence" -> Error
        else -> OnSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(trustColor),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = trustLabel,
            style = MaterialTheme.typography.labelSmall,
            color = trustColor,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = " · $stateLabel",
            style = MaterialTheme.typography.labelSmall,
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun SourceFailureSummary(
    failedCount: Int,
    allFailed: Boolean,
    onRetry: () -> Unit,
    onManageSources: () -> Unit,
) {
    val message = if (allFailed) {
        "No sources could be searched. Try again or manage your source providers."
    } else {
        "$failedCount source${if (failedCount == 1) "" else "s"} could not be searched."
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RetryActionButton(enabled = true, onClick = onRetry)
            ActionButton(label = "Manage Sources", enabled = true, onClick = onManageSources)
        }
    }
}

internal fun sourcePrimaryLine(item: LibraryItemEntity): String {
    val title = cleanSourceTitle(item.title.trim())
    val author = item.author.trim()
    return when {
        title.isBlank() -> author.ifBlank { "Untitled source" }
        author.isBlank() ||
            author.equals("Unknown", ignoreCase = true) ||
            title.equals(author, ignoreCase = true) -> title
        title.contains(author, ignoreCase = true) -> title
        else -> "$title by $author"
    }
}

/**
 * Extract the indexer/source label (e.g. "Tcsv", "Knaben", "Nzbindex") from
 * a raw torrent title. These appear as short alphabetic segments in the
 * leading metadata portion, before the real title starts.
 */

internal fun extractIndexerLabel(raw: String): String? {
    if (raw.isBlank()) return null
    val segments = raw.split("•", "|").map { it.trim() }.filter { it.isNotEmpty() }
    if (segments.size <= 1) return null

    val noiseKeywords = setOf(
        "audio", "ebook", "book", "standard", "pro", "direct",
        "torrent", "nzb", "usenet", "rss", "rssdler",
    )
    for (seg in segments) {
        val lower = seg.lowercase()
        if (lower in noiseKeywords) continue
        if (lower.matches(Regex("\\d+\\s*seeds?"))) continue
        if (lower.matches(Regex("\\d+\\s*seeders?"))) continue
        if (lower.matches(Regex("[a-z]{2,5}"))) return seg  // short label like "Tcsv"
        break  // hit a real title segment, stop looking
    }
    return null
}

/**
 * Strip leading metadata segments (format, quality, seeders, source labels)
 * from raw torrent titles, where leading segments duplicate structured fields.
 * Supports any JSON source format.
 */

internal fun cleanSourceTitle(raw: String): String {
    if (raw.isBlank()) return raw
    val segments = raw.split("•", "|").map { it.trim() }.filter { it.isNotEmpty() }
    if (segments.size <= 1) return raw

    // Leading segments that are just metadata noise — short, keyword-ish.
    // Keep scanning until we hit something that looks like a real title.
    val noiseKeywords = setOf(
        "audio", "ebook", "book", "standard", "pro", "direct",
        "torrent", "nzb", "usenet", "rss", "rssdler",
    )
    var firstReal = 0
    for ((i, seg) in segments.withIndex()) {
        val lower = seg.lowercase()
        val isNoise = lower in noiseKeywords
            || lower.matches(Regex("\\d+\\s*seeds?"))
            || lower.matches(Regex("\\d+\\s*seeders?"))
            || lower.length <= 3
            || lower.matches(Regex("[a-z]{2,5}")) // short source labels like "tcsv", "knaben"
        if (!isNoise) {
            firstReal = i
            break
        }
        firstReal = i + 1
    }
    val cleaned = segments.drop(firstReal).joinToString(" - ").trim()
    return cleaned.ifBlank { raw }
}

internal fun sourceDetailLines(item: LibraryItemEntity, @Suppress("UNUSED_PARAMETER") scraperName: String): List<String> {
    val parts = mutableListOf<String>()
    // Format (MP3, EPUB, etc.)
    if (item.format.name != "UNKNOWN") parts += item.format.name
    item.fileSize.takeIf { it > 0L }?.let { parts += formatFileSize(it) }
    item.sourceQuality?.displayLabel()?.let { parts += it }
    // Seeders — extracted from raw title since no structured field exists
    extractSeedsFromTitle(item.title)?.let { parts += it }
    // Indexer label extracted from raw title (e.g. "Tcsv", "Knaben")
    extractIndexerLabel(item.title)?.let { parts += it }
    val detail = parts.joinToString(" • ")
    return listOfNotNull(detail.takeIf { it.isNotBlank() })
}

/** Extract seed count from titles like "10 Seeds •" or "24 seeders". */
internal fun extractSeedsFromTitle(title: String): String? {
    val match = Regex("(\\d+)\\s+[Ss]eeds?").find(title)
        ?: Regex("(\\d+)\\s+[Ss]eeders?").find(title)
    return match?.let { "${it.groupValues[1]} seeds" }
}

@Composable
internal fun PendingFilePicker(
    files: List<DebridDownloadableFile>,
    onSelect: (DebridDownloadableFile) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(16.dp))
            .padding(14.dp),
    ) {
        Text(
            "Choose Source File",
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(8.dp))
        files.forEach { file ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceContainerHigh)
                    .clickable { onSelect(file) }
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        file.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${file.format.name} • ${formatFileSize(file.size)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                ActionButton(label = "Download", enabled = true) { onSelect(file) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
