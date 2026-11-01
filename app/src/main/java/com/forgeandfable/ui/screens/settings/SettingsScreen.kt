package com.forgeandfable.ui.screens.settings

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.semantics.selected
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Security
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
import com.forgeandfable.domain.player.BedtimeTimerPolicy
import com.forgeandfable.domain.player.BedtimeTimerSettings
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.player.ResumeRewindResolver
import com.forgeandfable.ui.screens.reader.ReaderPageStyleOptions
import com.forgeandfable.ui.theme.OnPrimary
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
    onNavigateToSources: () -> Unit = {},
    onOpenSection: (SettingsSection) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.scanStorage()
    }

    SettingsScaffold(title = "Settings", onNavigateBack = onNavigateBack) {
        SettingsIdentityHeader(
            titleCount = uiState.storageState.downloadedItemCount,
            onOpenStats = onNavigateToStats,
        )

        SettingsGroupHeader("Content")
        SettingsCard {
            SettingsRow(
                icon = Icons.Filled.AutoStories,
                title = "Sources & providers",
                subtitle = "TorBox, Real-Debrid, custom API sources",
                tag = activeProviderTag(uiState),
                onClick = onNavigateToSources,
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.Download,
                title = "Downloads & storage",
                subtitle = storageSummary(uiState),
                onClick = { onOpenSection(SettingsSection.DOWNLOADS) },
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.Email,
                title = "Send to Kindle",
                subtitle = uiState.kindleEmail.ifBlank { "No address set" },
                onClick = { onOpenSection(SettingsSection.KINDLE) },
            )
        }

        SettingsGroupHeader("Experience")
        SettingsCard {
            SettingsRow(
                icon = Icons.Filled.Headphones,
                title = "Playback",
                subtitle = playbackSummary(uiState),
                onClick = { onOpenSection(SettingsSection.PLAYBACK) },
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                title = "Reading",
                subtitle = readingSummary(uiState),
                onClick = { onOpenSection(SettingsSection.READING) },
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.Flag,
                title = "Reading goals",
                subtitle = goalsSummary(uiState),
                onClick = { onOpenSection(SettingsSection.GOALS) },
            )
        }

        SettingsGroupHeader("Data")
        SettingsCard {
            SettingsRow(
                icon = Icons.Filled.Refresh,
                title = "Backup & restore",
                subtitle = backupSummary(uiState),
                onClick = { onOpenSection(SettingsSection.BACKUP) },
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.Security,
                title = "Privacy",
                subtitle = "What backups include and omit",
                onClick = { onOpenSection(SettingsSection.PRIVACY) },
            )
        }

        Spacer(Modifier.height(20.dp))
        Text(
            text = "Version ${com.forgeandfable.BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The hub's sub-screens; the route layer maps these to destinations. */
enum class SettingsSection { PLAYBACK, READING, GOALS, DOWNLOADS, KINDLE, BACKUP, PRIVACY }



/** TorBox key, then Save & test, then the one switch that turns it on. */
@Composable
internal fun TorBoxProviderSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
) {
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

    Button(
        onClick = { viewModel.saveAndTestTorBox() },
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
            if (uiState.isTestingTorBoxConnection) "Testing…" else "Save & test",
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

    Spacer(Modifier.height(12.dp))
    // The only switch for this provider.
    ToggleSetting(
        label = "Enable TorBox",
        subtitle = "Use TorBox for magnet and hosted source downloads",
        checked = uiState.torBoxEnabled,
        onCheckedChange = { viewModel.toggleTorBox(it) },
    )
}

/** Real-Debrid token, then Save & test, then the one switch that turns it on. */
@Composable
internal fun RealDebridProviderSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
) {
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

    Button(
        onClick = { viewModel.saveAndTestRealDebrid() },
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
            if (uiState.isTestingRealDebridConnection) "Testing…" else "Save & test",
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

    Spacer(Modifier.height(12.dp))
    // The only switch for this provider.
    ToggleSetting(
        label = "Enable Real-Debrid",
        subtitle = "Use Real-Debrid for magnet and hosted source downloads",
        checked = uiState.realDebridEnabled,
        onCheckedChange = { viewModel.toggleRealDebrid(it) },
    )
}

@Composable
internal fun PlaybackSettingsSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
) {

    Text(
        text = "Default speed: ${PlaybackUx.formatSpeed(uiState.playbackSpeed)}",
        style = MaterialTheme.typography.labelMedium,
        color = OnSurfaceVariant,
    )
    // Wraps rather than scrolling sideways: eleven speeds and five intervals
    // do not fit a phone row, and the presets past the edge read as clipping.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlaybackUx.audiobookSpeeds.forEach { speed ->
            val selected = kotlin.math.abs(speed - uiState.playbackSpeed) < 0.001f
            Button(
                onClick = { viewModel.updatePlaybackSpeed(speed) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Primary else SurfaceContainerHighest,
                    contentColor = if (selected) SelectedChipContent else OnSurfaceVariant,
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
    // Wraps rather than scrolling sideways: eleven speeds and five intervals
    // do not fit a phone row, and the presets past the edge read as clipping.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ResumeRewindResolver.allowedSeconds.forEach { seconds ->
            val selected = seconds == uiState.resumeRewindSeconds
            Button(
                onClick = { viewModel.updateResumeRewindSeconds(seconds) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Primary else SurfaceContainerHighest,
                    contentColor = if (selected) SelectedChipContent else OnSurfaceVariant,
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

    BedtimeTimerSetting(
        settings = uiState.bedtimeTimer,
        onChange = viewModel::updateBedtimeTimer,
    )

    Spacer(Modifier.height(12.dp))

    ToggleSetting(
        label = "Fade out at chapter end",
        subtitle = "Gradually lower volume instead of stopping instantly when sleep timer reaches end of chapter",
        checked = uiState.fadeOutAtChapterEnd,
        onCheckedChange = viewModel::toggleFadeOutAtChapterEnd,
    )

    Spacer(Modifier.height(12.dp))

    ToggleSetting(
        label = "Continue to next book in series",
        subtitle = "When a book ends, start the next unfinished one in its series after a short countdown. A sleep timer still stops playback.",
        checked = uiState.continueToNextInSeries,
        onCheckedChange = viewModel::toggleContinueToNextInSeries,
    )
}

@Composable
internal fun ReadingSettingsSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
) {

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

    Spacer(Modifier.height(12.dp))

    ReaderPageStyleOptions(
        theme = uiState.readerTheme,
        margin = uiState.readerMargin,
        lineSpacing = uiState.readerLineSpacing,
        onTheme = viewModel::updateReaderTheme,
        onMargin = viewModel::updateReaderMargin,
        onLineSpacing = viewModel::updateReaderLineSpacing,
    )

    Spacer(Modifier.height(16.dp))

    ReadAloudSettings(uiState = uiState, viewModel = viewModel)
}

@Composable
internal fun DownloadsSettingsSection(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    onImportFiles: () -> Unit,
) {

    ToggleSetting(
        label = "Allow mobile data downloads",
        subtitle = "When off, automatic downloads wait for WiFi. Manual downloads still work.",
        checked = uiState.allowMobileDataDownloads,
        onCheckedChange = { viewModel.toggleAllowMobileDataDownloads(it) },
    )

    Spacer(Modifier.height(12.dp))

    ToggleSetting(
        label = "Remove downloads when finished",
        subtitle = "Frees space once you finish a downloaded book. The book, its progress and notes stay. Imported files are never removed.",
        checked = uiState.removeDownloadsWhenFinished,
        onCheckedChange = { viewModel.toggleRemoveDownloadsWhenFinished(it) },
    )

    Spacer(Modifier.height(12.dp))

    AudiobookDeliveryPreferenceSetting(
        selectedPreference = uiState.audiobookDeliveryPreference,
        onSelect = viewModel::updateAudiobookDeliveryPreference,
    )

    Spacer(Modifier.height(12.dp))

    Button(
        onClick = onImportFiles,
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
internal fun ReadingGoalsSection(
    uiState: SettingsUiState,
    onDailyPages: (String) -> Unit,
    onDailyMinutes: (String) -> Unit,
    onWeeklyPages: (String) -> Unit,
    onWeeklyMinutes: (String) -> Unit,
    onSuggestDefaults: () -> Unit,
) {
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
internal fun BackupSection(
    backup: BackupState,
    onCreateBackup: () -> Unit,
    onRestoreBackup: () -> Unit,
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
    }
}

private fun formatBackupTimestamp(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(timestamp))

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
private fun UnlinkedFilesRow(storage: StorageState, enabled: Boolean, onRemove: () -> Unit) {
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

@Composable
internal fun SettingsImportStatus(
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
internal fun ConnectionFeedback(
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
    // Wraps rather than scrolling sideways: eleven speeds and five intervals
    // do not fit a phone row, and the presets past the edge read as clipping.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    contentColor = if (selected) SelectedChipContent else OnSurfaceVariant,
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
    // Wraps rather than scrolling sideways: eleven speeds and five intervals
    // do not fit a phone row, and the presets past the edge read as clipping.
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PlaybackControlPolicy.allowedSeconds.forEach { seconds ->
            val selected = selectedSeconds == seconds
            Button(
                onClick = { onSelect(seconds) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Primary else SurfaceContainerHighest,
                    contentColor = if (selected) SelectedChipContent else OnSurfaceVariant,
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
internal fun KindleEmailSection(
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

/**
 * "Automatic sleep timer": a timer that starts by itself when playback starts
 * or resumes inside a nightly window (idea-2026-10-30-1).
 */
@Composable
private fun BedtimeTimerSetting(
    settings: BedtimeTimerSettings,
    onChange: ((BedtimeTimerSettings) -> BedtimeTimerSettings) -> Unit,
) {
    val from = BedtimeTimerPolicy.formatMinute(settings.startMinute)
    val to = BedtimeTimerPolicy.formatMinute(settings.endMinute)
    ToggleSetting(
        label = "Automatic sleep timer",
        subtitle = if (settings.enabled) {
            "Starts a ${bedtimeLengthLabel(settings.length)} timer when you listen between $from and $to"
        } else {
            "Start a sleep timer by itself when you listen at night"
        },
        checked = settings.enabled,
        onCheckedChange = { enabled -> onChange { it.copy(enabled = enabled) } },
    )
    if (!settings.enabled) return
    Spacer(Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Window", style = MaterialTheme.typography.bodyMedium, color = OnSurfaceVariant, modifier = Modifier.weight(1f))
        MinutePicker(label = "Automatic timer from", selectedMinute = settings.startMinute) { minute ->
            onChange { it.copy(startMinute = minute) }
        }
        Text("–", color = OnSurfaceVariant)
        MinutePicker(label = "Automatic timer until", selectedMinute = settings.endMinute) { minute ->
            onChange { it.copy(endMinute = minute) }
        }
    }
    Spacer(Modifier.height(8.dp))
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        (PlaybackUx.sleepTimerMinutes + BedtimeTimerSettings.END_OF_CHAPTER).forEach { length ->
            val selected = length == settings.length
            Button(
                onClick = { onChange { it.copy(length = length) } },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selected) Primary else SurfaceContainerHighest,
                    contentColor = if (selected) SelectedChipContent else OnSurfaceVariant,
                ),
                shape = RoundedCornerShape(8.dp),
                contentPadding = ButtonDefaults.ContentPadding,
            ) {
                Text(bedtimeLengthLabel(length), style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

private fun bedtimeLengthLabel(length: Int): String =
    if (length == BedtimeTimerSettings.END_OF_CHAPTER) "end of chapter" else "$length min"

/** A time of day in half-hour steps, as minutes after midnight. */
@Composable
private fun MinutePicker(
    label: String,
    selectedMinute: Int,
    onMinuteSelected: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val menuScroll = rememberScrollState()
    val rowPx = with(LocalDensity.current) { MenuRowHeight.roundToPx() }
    // Opens at the current time rather than at 00:00, with a row above it in view (lens ux-2026-11-01-5).
    LaunchedEffect(expanded) {
        if (!expanded) return@LaunchedEffect
        snapshotFlow { menuScroll.maxValue }.first { it in 1 until Int.MAX_VALUE }
        menuScroll.scrollTo(pickerScrollOffset(selectedMinute, rowPx))
    }
    Box {
        Text(
            text = BedtimeTimerPolicy.formatMinute(selectedMinute),
            style = MaterialTheme.typography.bodyMedium,
            color = Primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(SurfaceContainerHighest)
                .semantics { contentDescription = "$label ${BedtimeTimerPolicy.formatMinute(selectedMinute)}" }
                .clickable { expanded = true }
                .padding(horizontal = 10.dp, vertical = 6.dp),
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, scrollState = menuScroll) {
            (0 until 24 * 60 step PICKER_STEP_MINUTES).forEach { minute ->
                val current = minute == pickerSlot(selectedMinute) * PICKER_STEP_MINUTES
                DropdownMenuItem(
                    text = {
                        Text(
                            BedtimeTimerPolicy.formatMinute(minute),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (current) Primary else OnSurface,
                            fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    trailingIcon = if (current) {
                        { Icon(Icons.Filled.Check, contentDescription = null, tint = Primary) }
                    } else {
                        null
                    },
                    onClick = {
                        onMinuteSelected(minute)
                        expanded = false
                    },
                    modifier = Modifier
                        .height(MenuRowHeight)
                        .semantics { selected = current },
                )
            }
        }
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

/** Text on a selected (gold) setting chip: dark, so it reads at 4.5:1 or better (lens ux-2026-11-01-2). */
internal val SelectedChipContent = OnPrimary

private const val PICKER_STEP_MINUTES = 30
private val MenuRowHeight = 48.dp

/** Which half-hour row a time falls in. */
internal fun pickerSlot(minute: Int): Int = (minute.coerceIn(0, 24 * 60 - 1)) / PICKER_STEP_MINUTES

/** How far to scroll the time menu so [minute]'s row shows with one row above it. */
internal fun pickerScrollOffset(minute: Int, rowPx: Int): Int = ((pickerSlot(minute) - 1).coerceAtLeast(0)) * rowPx
