package com.forgeandfable.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.storage.StorageFormatting
import com.forgeandfable.data.storage.DownloadRecordFileState
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.PlaybackControlPolicy
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.player.ResumeRewindResolver
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.WhiteOverlay10
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToStats: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        viewModel.importFiles(uris)
    }
    val launchImportPicker = {
        importLauncher.launch(
            arrayOf(
                "application/epub+zip",
                "application/pdf",
                "audio/*",
                "application/octet-stream",
            ),
        )
    }
    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/gzip"),
    ) { uri ->
        if (uri != null) viewModel.createBackup(uri)
    }
    val restoreBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.restoreBackup(uri)
    }

    LaunchedEffect(uiState.saveSuccess) {
        if (uiState.saveSuccess) {
            kotlinx.coroutines.delay(2000)
            viewModel.clearSaveConfirmation()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.scanStorage()
    }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Top bar ─────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .background(SurfaceDim.copy(alpha = 0.8f))
                    .padding(horizontal = 16.dp)
                    .height(56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onNavigateBack() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Primary,
                    fontWeight = FontWeight.Bold,
                )
            }

            // ── Scrollable sections ─────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 32.dp),
            ) {

                if (onNavigateToStats != null) {
                    SectionHeader("Listening")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SurfaceContainerLow)
                            .clickable(onClick = onNavigateToStats)
                            .padding(16.dp)
                            .semantics {
                                contentDescription = "Open listening stats"
                                role = Role.Button
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Listening stats",
                                style = MaterialTheme.typography.labelLarge,
                                color = OnSurface,
                            )
                            Text(
                                "Streaks, time listened, and reading goals",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurfaceVariant,
                            )
                        }
                        Text("Open", style = MaterialTheme.typography.labelMedium, color = Primary)
                    }
                    Spacer(Modifier.height(20.dp))
                }

                // ── Section: TorBox ─────────────────────────────
                SectionHeader("TorBox Integration")

                // API Key
                Text(
                    "API Key",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                var torBoxKeyVisible by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = uiState.torBoxApiKey,
                    onValueChange = { viewModel.updateApiKey(it) },
                    placeholder = {
                        Text("Enter your TorBox API key", color = OnSurface.copy(alpha = 0.65f))
                    },
                    visualTransformation = if (torBoxKeyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        ApiKeyRevealToggle(
                            visible = torBoxKeyVisible,
                            onToggle = { torBoxKeyVisible = !torBoxKeyVisible },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next,
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Primary,
                        unfocusedBorderColor = SurfaceContainerHighest,
                        cursorColor = Primary,
                    ),
                )

                Spacer(Modifier.height(12.dp))

                // Enabled toggle
                ToggleSetting(
                    label = "Enable TorBox",
                    subtitle = "Use TorBox for magnet and hosted source downloads",
                    checked = uiState.torBoxEnabled,
                    onCheckedChange = { viewModel.toggleTorBox(it) },
                )

                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = { viewModel.testTorBoxConnection() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    enabled = !uiState.isTestingTorBoxConnection && !uiState.isSaving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceContainerHigh,
                        contentColor = Primary,
                        disabledContainerColor = SurfaceContainerHighest,
                        disabledContentColor = OnSurfaceVariant,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        if (uiState.isTestingTorBoxConnection) "Testing…" else "Test TorBox Connection",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                uiState.torBoxConnectionMessage?.let { message ->
                    Spacer(Modifier.height(10.dp))
                    ConnectionFeedback(
                        message = message,
                        isError = uiState.torBoxConnectionError,
                    )
                }

                Spacer(Modifier.height(24.dp))

                SectionHeader("Real-Debrid")

                Text(
                    "Real-Debrid API token",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                var realDebridKeyVisible by remember { mutableStateOf(false) }
                OutlinedTextField(
                    value = uiState.realDebridApiKey,
                    onValueChange = { viewModel.updateRealDebridApiKey(it) },
                    placeholder = {
                        Text("Enter your Real-Debrid API token", color = OnSurface.copy(alpha = 0.65f))
                    },
                    visualTransformation = if (realDebridKeyVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        ApiKeyRevealToggle(
                            visible = realDebridKeyVisible,
                            onToggle = { realDebridKeyVisible = !realDebridKeyVisible },
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next,
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Primary,
                        unfocusedBorderColor = SurfaceContainerHighest,
                        cursorColor = Primary,
                    ),
                )

                Spacer(Modifier.height(12.dp))

                ToggleSetting(
                    label = "Enable Real-Debrid",
                    subtitle = "Use Real-Debrid for magnet and hosted source downloads",
                    checked = uiState.realDebridEnabled,
                    onCheckedChange = { viewModel.toggleRealDebrid(it) },
                )

                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = { viewModel.testRealDebridConnection() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    enabled = !uiState.isTestingRealDebridConnection && !uiState.isSaving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceContainerHigh,
                        contentColor = Primary,
                        disabledContainerColor = SurfaceContainerHighest,
                        disabledContentColor = OnSurfaceVariant,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        if (uiState.isTestingRealDebridConnection) "Testing..." else "Test Real-Debrid",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                uiState.realDebridConnectionMessage?.let { message ->
                    Spacer(Modifier.height(10.dp))
                    ConnectionFeedback(
                        message = message,
                        isError = uiState.realDebridConnectionError,
                    )
                }

                Spacer(Modifier.height(24.dp))

                // ── Section: Playback ───────────────────────────
                SectionHeader("Playback")

                Text(
                    text = "Default speed: ${PlaybackUx.formatSpeed(uiState.playbackSpeed)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PlaybackUx.audiobookSpeeds.forEach { speed ->
                        val selected = kotlin.math.abs(speed - uiState.playbackSpeed) < 0.001f
                        Button(
                            onClick = { viewModel.updatePlaybackSpeed(speed) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Primary else SurfaceContainerHighest,
                                contentColor = if (selected) OnSurface else OnSurfaceVariant,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = ButtonDefaults.ContentPadding,
                        ) {
                            Text(PlaybackUx.formatSpeed(speed), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))

                PlaybackIntervalSetting(
                    label = "Rewind button",
                    selectedSeconds = uiState.rewindSeconds,
                    onSelect = viewModel::updateRewindSeconds,
                )

                Spacer(Modifier.height(16.dp))

                PlaybackIntervalSetting(
                    label = "Forward button",
                    selectedSeconds = uiState.forwardSeconds,
                    onSelect = viewModel::updateForwardSeconds,
                )

                Spacer(Modifier.height(16.dp))

                Text(
                    text = "Rewind after pause: ${ResumeRewindResolver.label(uiState.resumeRewindSeconds)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ResumeRewindResolver.allowedSeconds.forEach { seconds ->
                        val selected = seconds == uiState.resumeRewindSeconds
                        Button(
                            onClick = { viewModel.updateResumeRewindSeconds(seconds) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) Primary else SurfaceContainerHighest,
                                contentColor = if (selected) OnSurface else OnSurfaceVariant,
                            ),
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = ButtonDefaults.ContentPadding,
                        ) {
                            Text(
                                ResumeRewindResolver.label(seconds),
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                ToggleSetting(
                    label = "Loudness normalization",
                    subtitle = "Boost quiet audio for consistent volume across books",
                    checked = uiState.loudnessNormalizationEnabled,
                    onCheckedChange = { viewModel.toggleLoudnessNormalization(it) },
                )

                Spacer(Modifier.height(16.dp))

                // Shake to reset sleep timer
                ToggleSetting(
                    label = "Shake to reset sleep timer",
                    subtitle = if (uiState.shakeResetEnabled)
                        "Active ${String.format(Locale.US, "%02d:00", uiState.shakeResetWindowStart)} – " +
                            String.format(Locale.US, "%02d:00", uiState.shakeResetWindowEnd)
                    else
                        "Shake your device to restart the sleep timer",
                    checked = uiState.shakeResetEnabled,
                    onCheckedChange = { viewModel.toggleShakeReset(it) },
                )

                if (uiState.shakeResetEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "Window",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        HourPicker(
                            label = "From",
                            selectedHour = uiState.shakeResetWindowStart,
                            onHourSelected = { viewModel.setShakeWindowStart(it) },
                        )
                        Text("–", color = OnSurfaceVariant)
                        HourPicker(
                            label = "To",
                            selectedHour = uiState.shakeResetWindowEnd,
                            onHourSelected = { viewModel.setShakeWindowEnd(it) },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                ToggleSetting(
                    label = "Fade out at chapter end",
                    subtitle = "Gradually lower volume instead of stopping instantly when sleep timer reaches end of chapter",
                    checked = uiState.fadeOutAtChapterEnd,
                    onCheckedChange = viewModel::toggleFadeOutAtChapterEnd,
                )

                Spacer(Modifier.height(24.dp))

                // ── Section: Reading ────────────────────────────
                SectionHeader("Reading")

                // Font size
                Text(
                    text = "Font Size: ${uiState.fontSize}sp",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                )
                Slider(
                    value = uiState.fontSize.toFloat(),
                    onValueChange = { viewModel.updateFontSize(it.toInt()) },
                    valueRange = 12f..24f,
                    steps = 12,
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(
                        thumbColor = Primary,
                        activeTrackColor = Primary,
                        inactiveTrackColor = SurfaceContainerHighest,
                    ),
                )

                Spacer(Modifier.height(12.dp))

                // Font family picker (simplified)
                Text(
                    "Font Family",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("Inter", "Literata", "System").forEach { font ->
                        val isSelected = font == uiState.fontFamily
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelected) PrimaryContainer else SurfaceContainer
                                )
                                .clickable { viewModel.updateFontFamily(font) }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                font,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) SurfaceDim else OnSurface,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                ReadingGoalsSection(
                    uiState = uiState,
                    onDailyPages = viewModel::updateDailyPageGoal,
                    onDailyMinutes = viewModel::updateDailyMinutesGoal,
                    onWeeklyPages = viewModel::updateWeeklyPageGoal,
                    onWeeklyMinutes = viewModel::updateWeeklyMinutesGoal,
                    onSuggestDefaults = viewModel::suggestGoalDefaults,
                )

                Spacer(Modifier.height(24.dp))

                KindleEmailSection(
                    email = uiState.kindleEmail,
                    error = uiState.kindleEmailError,
                    onEmailChange = viewModel::updateKindleEmail,
                )

                Spacer(Modifier.height(24.dp))

                // ── Section: Downloads ──────────────────────────
                SectionHeader("Downloads")

                ToggleSetting(
                    label = "Allow mobile data downloads",
                    subtitle = "When off, automatic downloads wait for WiFi. Manual downloads still work.",
                    checked = uiState.allowMobileDataDownloads,
                    onCheckedChange = { viewModel.toggleAllowMobileDataDownloads(it) },
                )

                Spacer(Modifier.height(12.dp))

                AudiobookDeliveryPreferenceSetting(
                    selectedPreference = uiState.audiobookDeliveryPreference,
                    onSelect = viewModel::updateAudiobookDeliveryPreference,
                )

                Spacer(Modifier.height(12.dp))

                Button(
                    onClick = launchImportPicker,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    enabled = !uiState.isImporting && !uiState.isSaving,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SurfaceContainerHigh,
                        contentColor = Primary,
                        disabledContainerColor = SurfaceContainerHighest,
                        disabledContentColor = OnSurfaceVariant,
                    ),
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = "Import files",
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (uiState.isImporting) "Importing..." else "Import local files",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                SettingsImportStatus(
                    uiState = uiState,
                    onDismiss = viewModel::clearImportSummary,
                )

                Spacer(Modifier.height(24.dp))

                StorageSection(
                    storage = uiState.storageState,
                    onScan = viewModel::scanStorage,
                    onClearAll = viewModel::showClearAllConfirmation,
                    onClearSingle = viewModel::clearSingleDownload,
                    onRepairAll = viewModel::showRepairAllConfirmation,
                    onRepairSingle = viewModel::repairMissingDownloadRecord,
                )

                Spacer(Modifier.height(24.dp))

                BackupSection(
                    backup = uiState.backupState,
                    onCreateBackup = {
                        createBackupLauncher.launch(viewModel.defaultBackupFileName())
                    },
                    onRestoreBackup = {
                        restoreBackupLauncher.launch(arrayOf("application/gzip", "application/octet-stream", "*/*"))
                    },
                    onDismissMessage = viewModel::clearBackupMessage,
                )

                Spacer(Modifier.height(32.dp))

                // ── Save button ─────────────────────────────────
                Button(
                    onClick = { viewModel.saveSettings() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    enabled = !uiState.isSaving &&
                        !uiState.isTestingTorBoxConnection &&
                        !uiState.isTestingRealDebridConnection,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryContainer,
                        contentColor = SurfaceDim,
                    ),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text(
                        if (uiState.isSaving) "Saving…" else "Save Settings",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Version ${com.forgeandfable.BuildConfig.VERSION_NAME}",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // ── Save success snackbar ───────────────────────────────
        if (uiState.saveSuccess) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
            ) {
                Snackbar(
                    modifier = Modifier.padding(bottom = 64.dp),
                    containerColor = SurfaceContainer,
                    contentColor = Primary,
                ) {
                    Text("✓ Settings saved successfully")
                }
            }
        }

        if (uiState.storageState.showRepairAllConfirmation) {
            RepairMissingDownloadsDialog(
                storage = uiState.storageState,
                onDismiss = viewModel::dismissRepairAllConfirmation,
                onConfirm = viewModel::repairMissingDownloadRecords,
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
}

@Composable
private fun ApiKeyRevealToggle(
    visible: Boolean,
    onToggle: () -> Unit,
) {
    IconButton(onClick = onToggle) {
        Icon(
            imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
            contentDescription = if (visible) "Hide key" else "Show key",
            tint = OnSurfaceVariant,
        )
    }
}

@Composable
private fun ReadingGoalsSection(
    uiState: SettingsUiState,
    onDailyPages: (String) -> Unit,
    onDailyMinutes: (String) -> Unit,
    onWeeklyPages: (String) -> Unit,
    onWeeklyMinutes: (String) -> Unit,
    onSuggestDefaults: () -> Unit,
) {
    SectionHeader("Reading Goals")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(14.dp),
    ) {
        Text(
            "Set 0 for any goal you want to leave off.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GoalTextField(
                label = "Daily pages",
                value = uiState.dailyPageGoalText,
                onValueChange = onDailyPages,
                modifier = Modifier.weight(1f),
            )
            GoalTextField(
                label = "Daily minutes",
                value = uiState.dailyMinutesGoalText,
                onValueChange = onDailyMinutes,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GoalTextField(
                label = "Weekly pages",
                value = uiState.weeklyPageGoalText,
                onValueChange = onWeeklyPages,
                modifier = Modifier.weight(1f),
            )
            GoalTextField(
                label = "Weekly minutes",
                value = uiState.weeklyMinutesGoalText,
                onValueChange = onWeeklyMinutes,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onSuggestDefaults,
            colors = ButtonDefaults.buttonColors(
                containerColor = SurfaceContainerHigh,
                contentColor = Primary,
            ),
            shape = RoundedCornerShape(10.dp),
        ) {
            Text("Suggest defaults", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun GoalTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = modifier,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = ImeAction.Next,
        ),
        textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Primary,
            unfocusedBorderColor = SurfaceContainerHighest,
            cursorColor = Primary,
        ),
    )
}

@Composable
private fun BackupSection(
    backup: BackupState,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    SectionHeader("Backup & Restore")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(14.dp),
    ) {
        Text(
            "Manual backups include library metadata, progress, settings, sources, and speed overrides. API tokens and downloaded files are excluded.",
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
        if (backup.isExporting || backup.isImporting) {
            Spacer(Modifier.height(12.dp))
            Text(
                if (backup.isExporting) "Creating backup..." else "Restoring backup...",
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
                "${summary.importedItems} imported · ${summary.mergedItems} merged · ${summary.needingRedownload} need re-download",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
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
    }
}

private fun formatBackupTimestamp(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timestamp))

@Composable
private fun StorageSection(
    storage: StorageState,
    onScan: () -> Unit,
    onClearAll: () -> Unit,
    onClearSingle: (Long) -> Unit,
    onRepairAll: () -> Unit,
    onRepairSingle: (Long) -> Unit,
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
                        "${storage.downloadedItemCount} downloaded · ${storage.activeDownloadCount} active",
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
                enabled = storage.downloadedItemCount > 0 &&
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
            if (storage.downloadedItems.isEmpty()) {
                Text(
                    "No downloads yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
            } else {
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
private fun StorageItemRow(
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
                    DownloadRecordFileState.COMPLETE -> "${item.format} · ${StorageFormatting.formatFileSize(item.sizeBytes)}"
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
        IconButton(
            onClick = onClear,
            enabled = actionsEnabled,
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = if (isClearing) "Clearing ${item.title}" else "Clear ${item.title}",
                tint = if (actionsEnabled) Error else OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RepairMissingDownloadsDialog(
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
private fun ClearAllDownloadsDialog(
    storage: StorageState,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Clear all downloads?") },
        text = {
            Text(
                "${storage.downloadedItemCount} items and ${StorageFormatting.formatFileSize(storage.totalSizeBytes)} will be removed from this device. Library entries stay in your library.",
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

@Composable
private fun SettingsImportStatus(
    uiState: SettingsUiState,
    onDismiss: () -> Unit,
) {
    if (uiState.isImporting) {
        Spacer(Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(SurfaceContainerLow)
                .padding(12.dp),
        ) {
            Text(
                "Importing files...",
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { uiState.importProgress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
                color = Primary,
                trackColor = SurfaceContainerHighest,
            )
        }
        return
    }

    val summary = uiState.importSummary ?: return
    if (!summary.hasWork) return
    Spacer(Modifier.height(12.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceContainerLow)
            .clickable(onClick = onDismiss)
            .padding(12.dp),
    ) {
        Text(
            buildString {
                append("${summary.importedCount} imported")
                if (summary.duplicateCount > 0) append(" · ${summary.duplicateCount} duplicate")
                if (summary.failures.isNotEmpty()) append(" · ${summary.failures.size} failed")
            },
            style = MaterialTheme.typography.labelLarge,
            color = if (summary.failures.isEmpty()) Primary else Error,
        )
        summary.failures.take(3).forEach { failure ->
            Spacer(Modifier.height(4.dp))
            Text(
                failure,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ConnectionFeedback(
    message: String,
    isError: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isError) Error.copy(alpha = 0.14f) else SurfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) Error else Primary,
        )
    }
}

// ─── Reusable section header ─────────────────────────────────────

@Composable
private fun AudiobookDeliveryPreferenceSetting(
    selectedPreference: AudiobookDeliveryPreference,
    onSelect: (AudiobookDeliveryPreference) -> Unit,
) {
    Text(
        text = "Audiobook default action",
        style = MaterialTheme.typography.labelMedium,
        color = OnSurfaceVariant,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(
            AudiobookDeliveryPreference.STREAM_FIRST to "Stream first",
            AudiobookDeliveryPreference.DOWNLOAD_FIRST to "Download/local first",
        ).forEach { (preference, label) ->
            val selected = preference == selectedPreference
            Button(
                onClick = { onSelect(preference) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Primary else SurfaceContainerHighest,
                    contentColor = if (selected) OnSurface else OnSurfaceVariant,
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = ButtonDefaults.ContentPadding,
                modifier = Modifier.semantics {
                    role = Role.RadioButton
                    stateDescription = if (selected) "Selected" else "Not selected"
                },
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun PlaybackIntervalSetting(
    label: String,
    selectedSeconds: Int,
    onSelect: (Int) -> Unit,
) {
    Text(
        text = "$label: ${PlaybackControlPolicy.label(selectedSeconds)}",
        style = MaterialTheme.typography.labelMedium,
        color = OnSurfaceVariant,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlaybackControlPolicy.allowedSeconds.forEach { seconds ->
            val selected = selectedSeconds == seconds
            Button(
                onClick = { onSelect(seconds) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Primary else SurfaceContainerHighest,
                    contentColor = if (selected) OnSurface else OnSurfaceVariant,
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = ButtonDefaults.ContentPadding,
                modifier = Modifier.semantics {
                    stateDescription = if (selected) "Selected" else "Not selected"
                },
            ) {
                Text(PlaybackControlPolicy.label(seconds), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = OnSurfaceVariant,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

// ─── Reusable toggle row ─────────────────────────────────────────

@Composable
private fun ToggleSetting(
    label: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                role = Role.Switch
                contentDescription = "$label, $subtitle"
                stateDescription = if (checked) "On" else "Off"
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurface.copy(alpha = 0.7f),
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .width(44.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(if (checked) PrimaryContainer else SurfaceContainerHighest)
                .clickable { onCheckedChange(!checked) }
                .padding(2.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(OnSurface),
            )
        }
    }
}

@Composable
private fun KindleEmailSection(
    email: String,
    error: String?,
    onEmailChange: (String) -> Unit,
) {
    SectionHeader("Send-to-Kindle")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .padding(14.dp),
    ) {
        Text(
            "Kindle Email Address",
            style = MaterialTheme.typography.labelMedium,
            color = OnSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp),
        )
        OutlinedTextField(
            value = email,
            onValueChange = onEmailChange,
            placeholder = {
                Text("yourname@kindle.com", color = OnSurface.copy(alpha = 0.65f))
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done,
            ),
            isError = error != null,
            supportingText = error?.let {
                { Text(it, color = Error, style = MaterialTheme.typography.bodySmall) }
            },
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Primary,
                unfocusedBorderColor = SurfaceContainerHighest,
                cursorColor = Primary,
                errorBorderColor = Error,
            ),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Amazon requires you to add the sender's email to your Approved Personal Document E-mail List in Manage Your Content and Devices.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun HourPicker(
    @Suppress("UNUSED_PARAMETER") label: String,
    selectedHour: Int,
    onHourSelected: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Text(
            text = String.format(Locale.US, "%02d:00", selectedHour),
            style = MaterialTheme.typography.bodyMedium,
            color = Primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(SurfaceContainerHighest)
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            (0..23).forEach { hour ->
                DropdownMenuItem(
                    text = {
                        Text(
                            String.format(Locale.US, "%02d:00", hour),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    onClick = {
                        onHourSelected(hour)
                        expanded = false
                    },
                )
            }
        }
    }
}
