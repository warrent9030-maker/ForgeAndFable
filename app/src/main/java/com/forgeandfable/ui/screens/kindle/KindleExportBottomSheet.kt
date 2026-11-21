package com.forgeandfable.ui.screens.kindle

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary

/**
 * Bottom sheet shown when the user initiates Export to Kindle from the bulk actions toolbar.
 *
 * Only ebooks are shown (audiobooks are excluded since Send-to-Kindle doesn't support audio).
 * If audiobooks were in the selection, a notice tells the user how many were skipped.
 *
 * If a Kindle email is configured in settings, it's shown read-only and the Send button works.
 * If not configured, shows a message directing the user to Settings with a button to navigate there.
 *
 * @param selectedItems      The ebooks currently selected for export (audiobooks already filtered out).
 * @param audiobookCount     Number of audiobooks that were excluded from the selection.
 * @param kindleEmail        Pre-filled Kindle email from user settings (empty if not configured).
 * @param onSend             Called to start the export; the email is read from settings by the backend.
 * @param onDismiss          Sheet close request.
 * @param onNavigateToSettings Called when user taps the "Open Settings" button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KindleExportBottomSheet(
    selectedItems: List<LibraryItemEntity>,
    audiobookCount: Int = 0,
    kindleEmail: String,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
    onNavigateToSettings: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val emailConfigured = kindleEmail.isNotBlank()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                text = "Export to Kindle",
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "${selectedItems.size} ebook(s) selected",
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
            )

            if (audiobookCount > 0) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "⚠ $audiobookCount audiobook(s) skipped — Send-to-Kindle only supports ebooks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }

            Spacer(Modifier.height(16.dp))

            if (selectedItems.isEmpty()) {
                Text(
                    text = "No ebooks in your selection.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
            } else {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 200.dp),
                ) {
                    items(selectedItems, key = { it.id }) { item ->
                        Text(
                            text = "• ${item.title}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))

            if (emailConfigured) {
                // Show the configured email read-only
                Text(
                    text = "Kindle email:",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
                Text(
                    text = kindleEmail,
                    style = MaterialTheme.typography.bodyLarge,
                    color = OnSurface,
                    modifier = Modifier.padding(top = 4.dp),
                )

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = { onSend() },
                    enabled = selectedItems.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("Send to Kindle")
                }

                Spacer(Modifier.height(8.dp))

                TextButton(
                    onClick = onNavigateToSettings,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .height(18.dp),
                    )
                    Text("Change email in Settings")
                }
            } else {
                // No email configured — direct user to Settings
                Text(
                    text = "No Kindle email configured",
                    style = MaterialTheme.typography.bodyLarge,
                    color = OnSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Set your Kindle email address in Settings, then come back to export.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )

                Spacer(Modifier.height(20.dp))

                Button(
                    onClick = onNavigateToSettings,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = null,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .height(18.dp),
                    )
                    Text("Open Settings")
                }
            }
        }
    }
}
