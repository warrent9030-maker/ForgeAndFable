package com.forgeandfable.ui.screens.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.forgeandfable.data.download.DownloadRemovalPolicy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.model.downloadStateLabel
import com.forgeandfable.ui.model.isSavedInLibrary
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnError
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceDim
import java.io.File
import java.util.Locale

@Composable
internal fun ActionButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) Primary else SurfaceContainerHighest)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (enabled) SurfaceDim else OnSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun RetryActionButton(
    label: String = "Retry",
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (enabled) Error.copy(alpha = 0.8f) else SurfaceContainerHighest)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) OnError else OnSurfaceVariant,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

internal val inactiveDownloadStatuses = setOf(
    DownloadStatus.QUEUED,
    DownloadStatus.WAITING,
)

internal const val SOURCE_MEDIUM_CONFIDENCE_SCORE = 80

internal data class DetailPrimaryActionState(
    val label: String,
    val icon: ImageVector,
    val contentDescription: String,
    val enabled: Boolean,
    val progress: Float? = null,
    val indeterminateProgress: Boolean = false,
    /** Play/read actions, which [DetailPrimaryActionLabel] may relabel Resume. */
    val resumable: Boolean = false,
    /** Opens Sources instead of acting on the book. */
    val opensSources: Boolean = false,
)

internal object DetailPrimaryActionPolicy {
    fun resolve(
        item: LibraryItemEntity,
        progress: Float?,
        isStreamResolving: Boolean = false,
        noSourcesConfigured: Boolean = false,
    ): DetailPrimaryActionState {
        val hasLocalFile = item.canOpenLocalMedia()
        val isAudio = item.mediaType == MediaType.AUDIOBOOK
        return when {
            isStreamResolving && isAudio -> DetailPrimaryActionState(
                label = "Starting",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Starting stream",
                enabled = false,
                indeterminateProgress = true,
            )

            hasLocalFile && isAudio -> DetailPrimaryActionState(
                label = "Play",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Play audiobook",
                enabled = true,
                resumable = true,
            )

            hasLocalFile -> DetailPrimaryActionState(
                label = "Read",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Read book",
                enabled = true,
                resumable = true,
            )

            item.downloadStatus == DownloadStatus.DOWNLOADING -> DetailPrimaryActionState(
                label = progress?.let { "Downloading\n${it.formatPercent()}" } ?: "Downloading",
                icon = Icons.Filled.Download,
                contentDescription = "Downloading",
                enabled = false,
                progress = progress ?: 0f,
            )

            item.downloadStatus == DownloadStatus.PAUSED -> DetailPrimaryActionState(
                label = progress?.let { "Resume\n${it.formatPercent()}" } ?: "Resume",
                icon = Icons.Filled.Download,
                contentDescription = "Resume download",
                enabled = true,
                progress = progress ?: 0f,
            )

            item.downloadStatus == DownloadStatus.WAITING ||
                item.downloadStatus == DownloadStatus.QUEUED -> DetailPrimaryActionState(
                label = item.downloadStateLabel(progress),
                icon = Icons.Filled.Download,
                contentDescription = "Waiting to download",
                enabled = false,
            )

            // Nothing to search, so Play or Download could only fail; send the
            // user to where a source is added instead.
            noSourcesConfigured && item.downloadStatus == DownloadStatus.NONE -> DetailPrimaryActionState(
                label = "Set up a source",
                icon = Icons.Filled.Add,
                contentDescription = "Set up a source",
                enabled = true,
                opensSources = true,
            )

            // Stream-first: idle audiobooks Play the ranked best match. Download / alternate
            // sources remain available in the Sources list below.
            isAudio -> DetailPrimaryActionState(
                label = "Play",
                icon = Icons.Filled.PlayArrow,
                contentDescription = "Play best matching audiobook source",
                enabled = true,
                resumable = true,
            )

            item.downloadStatus == DownloadStatus.READY -> DetailPrimaryActionState(
                label = "Download",
                icon = Icons.Filled.Download,
                contentDescription = "Download",
                enabled = true,
            )

            item.downloadStatus == DownloadStatus.FAILED -> DetailPrimaryActionState(
                label = "Retry",
                icon = Icons.Filled.Download,
                contentDescription = "Retry download",
                enabled = true,
            )

            // Its download was removed to free space; the debrid record is kept.
            item.canDownloadAgain() -> DetailPrimaryActionState(
                label = "Download",
                icon = Icons.Filled.Download,
                contentDescription = "Download again",
                enabled = true,
            )

            !item.isSavedInLibrary() -> DetailPrimaryActionState(
                label = "Download",
                icon = Icons.Filled.Download,
                contentDescription = "Add to library and download",
                enabled = true,
            )

            else -> DetailPrimaryActionState(
                label = "Choose Source\nBelow",
                icon = Icons.Filled.Download,
                contentDescription = "Choose a download source below",
                enabled = false,
            )
        }
    }
}

internal fun LibraryItemEntity.canOpenLocalMedia(): Boolean =
    localFilePath?.takeIf { it.isNotBlank() }?.let { File(it).isFile } == true

internal fun LibraryItemEntity.canDownloadAgain(): Boolean =
    downloadStatus == DownloadStatus.NONE &&
        isSavedInLibrary() &&
        DownloadRemovalPolicy.hasDebridIdentity(this)

internal fun LibraryItemEntity.canStartDownloadFromPanel(): Boolean =
    downloadStatus == DownloadStatus.READY && (
        DownloadSourcePolicy.canStartTorBoxDownload(this) ||
            DownloadSourcePolicy.canStartRealDebridDownload(this)
        )

// ── Helpers ──────────────────────────────────────────────────────

internal fun formatDuration(ms: Long): String {
    val totalMinutes = ms / 60_000
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

internal fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return "Unknown size"
    val mb = bytes / (1024.0 * 1024.0)
    val gb = mb / 1024.0
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.1f GB", gb)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }
}

internal fun formatSeriesLabel(seriesName: String, seriesNumber: Double?): String =
    if (seriesNumber != null) {
        "$seriesName #${seriesNumber.formatSeriesNumber()}"
    } else {
        seriesName
    }

internal fun Float.formatPercent(): String =
    "${(coerceIn(0f, 1f) * 100).toInt()}%"
