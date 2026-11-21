package com.forgeandfable.ui.screens.settings

import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.domain.player.ResumeRewindResolver
import com.forgeandfable.ui.screens.reader.ReaderPageStyleOptions
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceDim
import java.util.Locale

internal const val TorBoxKeyFieldTag = "TorBoxKeyField"
internal const val TorBoxSaveButtonTag = "TorBoxSaveButton"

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
        modifier = Modifier.fillMaxWidth().testTag(TorBoxKeyFieldTag),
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
            .height(48.dp)
            .testTag(TorBoxSaveButtonTag),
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
internal fun ApiKeyRevealToggle(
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
internal fun GoalTextField(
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
