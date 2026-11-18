package com.forgeandfable.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun BackupSection(
    backup: BackupState,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onRestoreAutomaticBackup: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(14.dp),
    ) {
        Text(
            "Your library records — titles, reading and listening positions, collections, bookmarks " +
                "and settings — are copied into your device's own backup automatically, and a new " +
                "phone offers to restore them on its empty shelf.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "A manual backup is a file you keep yourself. It holds the same records and nothing else: " +
                "API tokens, provider links, local file paths and the book files are never included, " +
                "so imported books have to be put back on the new device.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        backup.lastBackupAt?.let { timestamp ->
            Spacer(Modifier.height(8.dp))
            Text(
                "Last backup: ${formatBackupTimestamp(timestamp)}",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        if (backup.isExporting || backup.isImporting || backup.isRestoringSnapshot) {
            Spacer(Modifier.height(12.dp))
            Text(
                when {
                    backup.isExporting -> "Creating backup..."
                    backup.isRestoringSnapshot -> "Restoring from this device..."
                    else -> "Restoring backup..."
                },
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { backup.progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = Primary,
                trackColor = SurfaceContainerHighest,
            )
        }
        backup.message?.let { message ->
            Spacer(Modifier.height(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = Primary,
                modifier = Modifier.clickable(onClick = onDismissMessage),
            )
        }
        backup.error?.let { error ->
            Spacer(Modifier.height(10.dp))
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = Error,
                modifier = Modifier.clickable(onClick = onDismissMessage),
            )
        }
        backup.importSummary?.let { summary ->
            Spacer(Modifier.height(8.dp))
            Text(
                "${summary.importedItems} imported · ${summary.mergedItems} merged · ${summary.needingRedownload} queued for re-download",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
            if (summary.warnings.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    summary.warnings.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = Error,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onCreateBackup,
                enabled = !backup.isExporting && !backup.isImporting,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceContainerHigh,
                    contentColor = Primary,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Create Backup", style = MaterialTheme.typography.labelMedium)
            }
            Button(
                onClick = onRestoreBackup,
                enabled = !backup.isExporting && !backup.isImporting,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SurfaceContainerHigh,
                    contentColor = Primary,
                ),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Restore", style = MaterialTheme.typography.labelMedium)
            }
        }
        backup.snapshot?.let { snapshot ->
            Spacer(Modifier.height(12.dp))
            Text(
                "The automatic copy on this device holds ${snapshot.libraryItemCount} " +
                    "${if (snapshot.libraryItemCount == 1) "book" else "books"} from " +
                    "${formatBackupTimestamp(snapshot.exportedAt)}.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
            TextButton(
                onClick = onRestoreAutomaticBackup,
                enabled = !backup.isExporting && !backup.isImporting && !backup.isRestoringSnapshot,
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(
                    "Restore this copy",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                )
            }
        }
    }
}

internal fun formatBackupTimestamp(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timestamp))
