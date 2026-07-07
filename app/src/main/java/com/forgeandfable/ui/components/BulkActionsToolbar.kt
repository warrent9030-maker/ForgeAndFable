package com.forgeandfable.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.SendToMobile
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.WhiteOverlay10

/**
 * Anchored bottom toolbar that appears when the user has items selected.
 *
 * @param selectedCount Number of items currently selected.
 * @param canSelectAll Whether the "Select All" action should be shown.
 * @param onSelectAll Select every item.
 * @param onClear Deselect all and exit selection mode.
 * @param onAddToCollection Open the AddToCollection sheet for the selection.
 * @param onRemoveFromLibrary Open the confirm-delete dialog for the selection.
 * @param onExportToDevice Open the system file picker to save selected items
 *   to a user-chosen folder. Each item is written using its title and format
 *   extension (e.g. "Project Hail Mary.epub").
 * @param onExportToKindle Trigger the Export to Kindle flow.
 */
@Composable
fun BulkActionsToolbar(
    selectedCount: Int,
    canSelectAll: Boolean,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onAddToCollection: () -> Unit,
    onRemoveFromLibrary: () -> Unit,
    onExportToDevice: () -> Unit,
    onExportToKindle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (selectedCount > 0) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(SurfaceContainerHighest)
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .zIndex(2f),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                // Selected count + clear
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "$selectedCount selected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = OnSurface,
                    )
                    Spacer(Modifier.width(4.dp))
                    TextButton(onClick = onClear) {
                        Text("Clear", color = Primary)
                    }
                }

                // Actions
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (canSelectAll) {
                        IconButton(onClick = onSelectAll) {
                            Icon(
                                imageVector = Icons.Default.SelectAll,
                                contentDescription = "Select all",
                                tint = OnSurfaceVariant,
                            )
                        }
                    }
                    // Add to collection — gold filled circle (matches mockup CTA pattern).
                    IconButton(
                        onClick = onAddToCollection,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Primary.copy(alpha = 0.12f))
                            .size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = "Add to collection",
                            tint = Primary,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    // Save to device — gold filled circle. Opens the system
                    // folder picker (SAF OpenDocumentTree); user picks a
                    // destination, each selected file is written there with
                    // its title + format extension as the filename.
                    IconButton(
                        onClick = onExportToDevice,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Primary.copy(alpha = 0.12f))
                            .size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.IosShare,
                            contentDescription = "Save to device",
                            tint = Primary,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    // Remove from library — error-tinted, destructive.
                    IconButton(
                        onClick = onRemoveFromLibrary,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f))
                            .size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Remove from library",
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    // Export to Kindle (existing).
                    IconButton(
                        onClick = onExportToKindle,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Primary.copy(alpha = 0.12f))
                            .size(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.SendToMobile,
                            contentDescription = "Export to Kindle",
                            tint = Primary,
                        )
                    }
                }
            }
        }
    }
}
