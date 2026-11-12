package com.forgeandfable.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.storage.StorageFormatting
import com.forgeandfable.data.storage.DownloadRecordFileState
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest

@Composable
internal fun StorageSection(
    storage: StorageState,
    onScan: () -> Unit,
    onClearAll: () -> Unit,
    onClearSingle: (Long) -> Unit,
    onRepairAll: () -> Unit,
    onRepairSingle: (Long) -> Unit,
    onRemoveUnlinked: () -> Unit,
) {
    SectionHeader("Storage")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(14.dp),
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        StorageFormatting.formatFileSize(storage.totalSizeBytes),
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurface,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        storage.countSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onScan,
                    enabled = !storage.isScanning && !storage.isClearing && storage.clearingItemId == null,
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Rescan storage", tint = Primary)
                }
            }

            if (storage.isScanning || storage.isClearing) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth(),
                    color = Primary,
                    trackColor = SurfaceContainerHighest,
                )
            }

            storage.error?.let { error ->
                Spacer(Modifier.height(10.dp))
                Text(error, style = MaterialTheme.typography.bodySmall, color = Error)
            }

            if (storage.activeDownloadCount > 0) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "${storage.activeDownloadCount} items currently downloading. Clearing is disabled during downloads.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }

            if (storage.missingDownloadItemCount > 0) {
                Spacer(Modifier.height(10.dp))
                Text("${storage.missingDownloadItemCount} records have missing local files", style = MaterialTheme.typography.labelLarge, color = Error)
                Text("Repair keeps library metadata and progress, clears stale paths/status, and never deletes files.", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = onRepairAll,
                    enabled = !storage.isScanning && !storage.isClearing && !storage.isRepairing && storage.repairingItemId == null,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = SurfaceContainerHigh, contentColor = Error),
                    shape = RoundedCornerShape(10.dp),
                ) { Text(if (storage.isRepairing) "Repairing..." else "Repair records (${storage.missingDownloadItemCount})") }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onClearAll,
                enabled = storage.canClearAll &&
                    storage.activeDownloadCount == 0 &&
                    !storage.isScanning &&
                    !storage.isClearing &&
                    storage.clearingItemId == null,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceContainerHigh,
                    contentColor = Error,
                    disabledContainerColor = SurfaceContainerHighest,
                    disabledContentColor = OnSurfaceVariant,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    if (storage.isClearing) "Clearing..." else "Clear All Downloads",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(12.dp))
            if (storage.unlinkedFiles.isNotEmpty()) {
                UnlinkedFilesRow(
                    storage = storage,
                    enabled = storage.activeDownloadCount == 0 &&
                        !storage.isScanning &&
                        !storage.isClearing &&
                        storage.clearingItemId == null,
                    onRemove = onRemoveUnlinked,
                )
            }
            if (storage.downloadedItems.isEmpty() && storage.unlinkedFiles.isEmpty()) {
                Text(
                    "No downloads yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
            } else if (storage.downloadedItems.isNotEmpty()) {
                var showAllDownloads by remember { mutableStateOf(false) }
                val collapsedLimit = 20
                val visibleDownloads = if (showAllDownloads) {
                    storage.downloadedItems
                } else {
                    storage.downloadedItems.take(collapsedLimit)
                }
                visibleDownloads.forEach { item ->
                    StorageItemRow(
                        item = item,
                        isClearing = storage.clearingItemId == item.id,
                        actionsEnabled = storage.activeDownloadCount == 0 &&
                            !storage.isScanning &&
                            !storage.isClearing &&
                            storage.clearingItemId == null,
                        onClear = { onClearSingle(item.id) },
                        onRepair = { onRepairSingle(item.id) },
                    )
                }
                if (storage.downloadedItems.size > collapsedLimit) {
                    Text(
                        text = if (showAllDownloads) {
                            "Show fewer"
                        } else {
                            "Show all ${storage.downloadedItems.size} downloads"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Primary,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showAllDownloads = !showAllDownloads }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun StorageItemRow(
    item: StorageItemState,
    isClearing: Boolean,
    actionsEnabled: Boolean,
    onClear: () -> Unit,
    onRepair: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                item.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
            )
            Text(
                when (item.fileState) {
                    DownloadRecordFileState.COMPLETE ->
                        (if (item.isImported) "Imported · " else "") +
                            "${item.format} · ${StorageFormatting.formatFileSize(item.sizeBytes)}"
                    DownloadRecordFileState.PARTIAL -> "Partial download · ${item.missingFileCount} file missing"
                    DownloadRecordFileState.MISSING -> "Local file missing"
                    DownloadRecordFileState.EMPTY_PATHS -> "Downloaded record has no local path"
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (item.fileState == DownloadRecordFileState.COMPLETE) OnSurfaceVariant else Error,
            )
            if (item.fileState != DownloadRecordFileState.COMPLETE) {
                Text("Repair record", color = Primary, style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clickable(enabled = actionsEnabled, onClick = onRepair).padding(top = 4.dp))
            }
        }
        // An imported file can't be downloaded again, so there is no delete
        // here; removing the book from the library is the way to drop it.
        if (!item.isImported) {
            IconButton(
                onClick = onClear,
                enabled = actionsEnabled,
            ) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = if (isClearing) "Removing ${item.title}" else "Remove download of ${item.title}",
                    tint = if (actionsEnabled) Error else OnSurfaceVariant,
                )
            }
        }
    }
}

/**
 * Files in the downloads folder that no book points at, such as an earlier
 * copy of a book downloaded twice. Shown so the Clear all figure adds up.
 */

@Composable
internal fun UnlinkedFilesRow(storage: StorageState, enabled: Boolean, onRemove: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Unlinked files", style = MaterialTheme.typography.labelLarge, color = OnSurface, maxLines = 1)
            Text(
                "${storage.unlinkedFileLabel} · ${StorageFormatting.formatFileSize(storage.unlinkedSizeBytes)} · not part of any book",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove, enabled = enabled) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Remove unlinked files",
                tint = if (enabled) Error else OnSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun RemoveUnlinkedFilesDialog(
    storage: StorageState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove unlinked files?") },
        text = {
            Text(
                "Frees ${StorageFormatting.formatFileSize(storage.unlinkedSizeBytes)} on this device. " +
                    "${if (storage.unlinkedFiles.size == 1) "This file" else "These ${storage.unlinkedFiles.size} files"} " +
                    "in the downloads folder ${if (storage.unlinkedFiles.size == 1) "isn't" else "aren't"} part of any book in your library. " +
                    "Your books and downloads are kept.",
                color = OnSurfaceVariant,
            )
        },
        confirmButton = {
            Text(
                "Remove",
                color = Error,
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
    )
}

@Composable
internal fun RepairMissingDownloadsDialog(
    storage: StorageState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Repair missing download records?") },
        text = { Text("This clears stale local paths and download status for ${storage.missingDownloadItemCount} records. Library metadata and progress are retained. No files are deleted.") },
        confirmButton = { Text("Repair records", color = Error, modifier = Modifier.clickable(onClick = onConfirm).padding(12.dp)) },
        dismissButton = { Text("Cancel", modifier = Modifier.clickable(onClick = onDismiss).padding(12.dp)) },
        containerColor = SurfaceContainer,
    )
}

@Composable
internal fun RemoveDownloadDialog(
    item: StorageItemState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove download?") },
        text = {
            Text(
                "Frees ${StorageFormatting.formatFileSize(item.sizeBytes)} on this device. " +
                    "${item.title} stays in your library with its progress, bookmarks and highlights, " +
                    "and you can download it again.",
                color = OnSurfaceVariant,
            )
        },
        confirmButton = {
            Text(
                "Remove",
                color = Error,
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
    )
}

@Composable
internal fun ClearAllDownloadsDialog(
    storage: StorageState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear all downloads?") },
        text = {
            Text(
                storage.clearAllSummary,
                color = OnSurfaceVariant,
            )
        },
        confirmButton = {
            Text(
                "Clear",
                color = Error,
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
