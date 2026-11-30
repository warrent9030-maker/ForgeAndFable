package com.forgeandfable.ui.screens.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.storage.StorageFormatting
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary

/** Labels for the row under a library book's Play button. */
internal object DetailSecondaryActionLabels {
    fun playNext(isPick: Boolean): String = if (isPick) "Queued next" else "Play next"

    fun playNextDescription(isPick: Boolean): String = if (isPick) "Remove from Play next" else "Play next"

    fun removeDownload(bytes: Long, isRemoving: Boolean): String =
        if (isRemoving) "Removing…" else "Remove · ${StorageFormatting.formatFileSize(bytes)}"

    fun removeDownloadDescription(bytes: Long, isRemoving: Boolean): String =
        if (isRemoving) "Removing download" else "Remove download, ${StorageFormatting.formatFileSize(bytes)}"
}

/**
 * "Play next" and "Remove download" share one secondary row with icons.
 * Remove is neutral rather than accent so it doesn't read as a primary action
 * beside Play; it still asks before deleting (lens ux-2026-10-29-4).
 */
@Composable
internal fun DetailSecondaryActions(
    showPlayNext: Boolean,
    isPlayNextPick: Boolean,
    removableDownloadBytes: Long?,
    isRemovingDownload: Boolean,
    onTogglePlayNext: () -> Unit,
    onRemoveDownload: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!showPlayNext && removableDownloadBytes == null) return
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showPlayNext) {
            SecondaryAction(
                icon = if (isPlayNextPick) Icons.AutoMirrored.Filled.PlaylistAddCheck else Icons.Filled.QueuePlayNext,
                label = DetailSecondaryActionLabels.playNext(isPlayNextPick),
                description = DetailSecondaryActionLabels.playNextDescription(isPlayNextPick),
                tint = Primary,
                onClick = onTogglePlayNext,
            )
        }
        removableDownloadBytes?.let { bytes ->
            SecondaryAction(
                icon = Icons.Outlined.Delete,
                label = DetailSecondaryActionLabels.removeDownload(bytes, isRemovingDownload),
                description = DetailSecondaryActionLabels.removeDownloadDescription(bytes, isRemovingDownload),
                tint = OnSurfaceVariant,
                enabled = !isRemovingDownload,
                onClick = onRemoveDownload,
            )
        }
    }
}

@Composable
private fun SecondaryAction(
    icon: ImageVector,
    label: String,
    description: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = tint),
        // Tighter than the M3 default so both fit one row at 1.3x font on a phone.
        contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        modifier = Modifier.semantics { contentDescription = description },
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, maxLines = 1)
    }
}
