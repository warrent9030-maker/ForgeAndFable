package com.forgeandfable.ui.screens.settings

import com.forgeandfable.data.localimport.LocalFileImportMetadata
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceDim
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * The settings sub-screens.
 *
 * Each one hosts the sections the hub's row promises and nothing else. They all
 * share the one [SettingsViewModel] and the existing save path, so the settings
 * themselves behave exactly as they did on the single scrolling screen.
 */
@Composable
fun PlaybackSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsSaveConfirmationEffect(viewModel, uiState.saveSuccess)
    SettingsScaffold(title = "Playback", onNavigateBack = onNavigateBack) {
        PlaybackSettingsSection(uiState = uiState, viewModel = viewModel)
        SettingsSaveButton(uiState = uiState, onSave = viewModel::saveSettings)
    }
}

@Composable
fun ReadingSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsSaveConfirmationEffect(viewModel, uiState.saveSuccess)
    SettingsScaffold(title = "Reading", onNavigateBack = onNavigateBack) {
        ReadingSettingsSection(uiState = uiState, viewModel = viewModel)
        SettingsSaveButton(uiState = uiState, onSave = viewModel::saveSettings)
    }
}

@Composable
fun ReadingGoalsSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsSaveConfirmationEffect(viewModel, uiState.saveSuccess)
    SettingsScaffold(title = "Reading goals", onNavigateBack = onNavigateBack) {
        ReadingGoalsSection(
            uiState = uiState,
            onDailyPages = viewModel::updateDailyPageGoal,
            onDailyMinutes = viewModel::updateDailyMinutesGoal,
            onWeeklyPages = viewModel::updateWeeklyPageGoal,
            onWeeklyMinutes = viewModel::updateWeeklyMinutesGoal,
            onSuggestDefaults = viewModel::suggestGoalDefaults,
        )
        SettingsSaveButton(uiState = uiState, onSave = viewModel::saveSettings)
    }
}

@Composable
fun KindleSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsSaveConfirmationEffect(viewModel, uiState.saveSuccess)
    SettingsScaffold(title = "Send to Kindle", onNavigateBack = onNavigateBack) {
        KindleEmailSection(
            email = uiState.kindleEmail,
            error = uiState.kindleEmailError,
            onEmailChange = viewModel::updateKindleEmail,
        )
        SettingsSaveButton(uiState = uiState, onSave = viewModel::saveSettings)
    }
}

@Composable
fun DownloadsSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SettingsSaveConfirmationEffect(viewModel, uiState.saveSuccess)
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris -> viewModel.importFiles(uris) }

    LaunchedEffect(Unit) { viewModel.scanStorage() }

    SettingsScaffold(title = "Downloads & storage", onNavigateBack = onNavigateBack) {
        DownloadsSettingsSection(
            uiState = uiState,
            viewModel = viewModel,
            onImportFiles = {
                importLauncher.launch(
                    LocalFileImportMetadata.PICKER_MIME_TYPES,
                )
            },
        )
        Spacer(Modifier.height(24.dp))
        StorageSection(
            storage = uiState.storageState,
            onScan = viewModel::scanStorage,
            onClearAll = viewModel::showClearAllConfirmation,
            onClearSingle = viewModel::requestClearSingleDownload,
            onRepairAll = viewModel::showRepairAllConfirmation,
            onRepairSingle = viewModel::repairMissingDownloadRecord,
            onRemoveUnlinked = viewModel::requestRemoveUnlinkedFiles,
        )
        SettingsSaveButton(uiState = uiState, onSave = viewModel::saveSettings)
    }

    if (uiState.storageState.showRepairAllConfirmation) {
        RepairMissingDownloadsDialog(
            storage = uiState.storageState,
            onDismiss = viewModel::dismissRepairAllConfirmation,
            onConfirm = viewModel::repairMissingDownloadRecords,
        )
    }
    uiState.storageState.pendingClearItemId
        ?.let { id -> uiState.storageState.downloadedItems.firstOrNull { it.id == id } }
        ?.let { item ->
            RemoveDownloadDialog(
                item = item,
                onDismiss = viewModel::dismissClearSingleDownload,
                onConfirm = viewModel::confirmClearSingleDownload,
            )
        }
    if (uiState.storageState.showRemoveUnlinkedConfirmation) {
        RemoveUnlinkedFilesDialog(
            storage = uiState.storageState,
            onDismiss = viewModel::dismissRemoveUnlinkedFiles,
            onConfirm = viewModel::removeUnlinkedFiles,
        )
    }
    if (uiState.storageState.showClearAllConfirmation) {
        ClearAllDownloadsDialog(
            storage = uiState.storageState,
            onDismiss = viewModel::dismissClearAllConfirmation,
            onConfirm = viewModel::clearAllDownloads,
        )
    }
}

@Composable
fun BackupSettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gzip"),
    ) { uri -> if (uri != null) viewModel.createBackup(uri) }
    val restoreBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri -> if (uri != null) viewModel.restoreBackup(uri) }

    SettingsScaffold(title = "Backup & restore", onNavigateBack = onNavigateBack) {
        BackupSection(
            backup = uiState.backupState,
            onCreateBackup = { createBackupLauncher.launch(viewModel.defaultBackupFileName()) },
            onRestoreBackup = {
                restoreBackupLauncher.launch(
                    arrayOf("application/gzip", "application/octet-stream", "*/*"),
                )
            },
            onRestoreAutomaticBackup = viewModel::restoreFromAutomaticBackup,
            onDismissMessage = viewModel::clearBackupMessage,
        )
    }
}

/**
 * States what backups carry and what they deliberately leave behind. The rules
 * themselves live in BackupSanitizer; this only reports them.
 */
@Composable
fun PrivacySettingsScreen(onNavigateBack: () -> Unit) {
    SettingsScaffold(title = "Privacy", onNavigateBack = onNavigateBack) {
        SettingsGroupHeader("Backups include")
        SettingsCard {
            PrivacyLine("Your library — titles, authors, covers and progress")
            SettingsRowDivider()
            PrivacyLine("Collections, bookmarks and highlights")
            SettingsRowDivider()
            PrivacyLine("Settings such as playback speed and reading goals")
        }

        SettingsGroupHeader("Backups omit")
        SettingsCard {
            PrivacyLine("Provider credentials — TorBox, Real-Debrid and custom API source keys")
            SettingsRowDivider()
            PrivacyLine("Remote URLs and provider file identifiers")
            SettingsRowDivider()
            PrivacyLine("Local file paths from this device")
            SettingsRowDivider()
            PrivacyLine("Book files — imports and downloads stay on the device they were added to")
        }

        Spacer(Modifier.height(16.dp))
        Text(
            text = "Restoring a backup asks you to re-enter credentials for any " +
                "authenticated source, because they were never written to the file.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun PrivacyLine(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = OnSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 13.dp),
    )
}

@Composable
private fun SettingsSaveButton(
    uiState: SettingsUiState,
    onSave: () -> Unit,
) {
    Spacer(Modifier.height(28.dp))
    Button(
        onClick = onSave,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        enabled = !uiState.isSaving &&
            !uiState.isTestingTorBoxConnection &&
            !uiState.isTestingRealDebridConnection,
        colors = ButtonDefaults.buttonColors(
            containerColor = PrimaryContainer,
            contentColor = SurfaceDim,
        ),
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(
            text = when {
                uiState.isSaving -> "Saving…"
                uiState.saveSuccess -> "Saved"
                else -> "Save settings"
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun SettingsSaveConfirmationEffect(
    viewModel: SettingsViewModel,
    saveSuccess: Boolean,
) {
    LaunchedEffect(saveSuccess) {
        if (saveSuccess) {
            kotlinx.coroutines.delay(2000)
            viewModel.clearSaveConfirmation()
        }
    }
}

// ── Hub row summaries ────────────────────────────────────────────

internal fun activeProviderTag(uiState: SettingsUiState): String? {
    val active = listOf(uiState.torBoxEnabled, uiState.realDebridEnabled).count { it }
    return if (active == 0) null else "$active active"
}

internal fun storageSummary(uiState: SettingsUiState): String {
    val storage = uiState.storageState
    if (storage.downloadedItemCount == 0) return "Nothing downloaded yet"
    val files = if (storage.downloadedItemCount == 1) "1 file" else "${storage.downloadedItemCount} files"
    return "${formatBytes(storage.totalSizeBytes)} used · $files"
}

internal fun playbackSummary(uiState: SettingsUiState): String =
    "Speed ${PlaybackUx.formatSpeed(uiState.playbackSpeed)} · " +
        "skip ${uiState.rewindSeconds}s / ${uiState.forwardSeconds}s"

internal fun readingSummary(uiState: SettingsUiState): String =
    "${uiState.fontFamily.label} · ${uiState.fontSize}sp"

internal fun goalsSummary(uiState: SettingsUiState): String {
    val minutes = uiState.dailyMinutesGoalText.toIntOrNull() ?: 0
    val pages = uiState.weeklyPageGoalText.toIntOrNull() ?: 0
    return when {
        minutes > 0 && pages > 0 -> "$minutes min daily · $pages pages weekly"
        minutes > 0 -> "$minutes min daily"
        pages > 0 -> "$pages pages weekly"
        else -> "No goals set"
    }
}

internal fun backupSummary(uiState: SettingsUiState): String {
    val last = uiState.backupState.lastBackupAt ?: return "No manual backup yet"
    val days = TimeUnit.MILLISECONDS.toDays(System.currentTimeMillis() - last)
    return when {
        days <= 0L -> "Last backup today"
        days == 1L -> "Last backup yesterday"
        days < 30L -> "Last backup $days days ago"
        else -> "Last backup " + SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(last))
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    val gb = mb / 1024.0
    return if (gb >= 1.0) {
        String.format(Locale.US, "%.1f GB", gb)
    } else {
        String.format(Locale.US, "%.0f MB", mb)
    }
}
