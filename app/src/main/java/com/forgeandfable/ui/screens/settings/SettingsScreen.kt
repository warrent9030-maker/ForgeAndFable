package com.forgeandfable.ui.screens.settings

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

    LaunchedEffect(uiState.saveSuccess) {
        if (uiState.saveSuccess) {
            kotlinx.coroutines.delay(2000)
            viewModel.clearSaveConfirmation()
        }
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

                // ── Section: TorBox ─────────────────────────────
                SectionHeader("TorBox Integration")

                // API Key
                Text(
                    "API Key",
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                OutlinedTextField(
                    value = uiState.torBoxApiKey,
                    onValueChange = { viewModel.updateApiKey(it) },
                    placeholder = {
                        Text("Enter your TorBox API key", color = OnSurface.copy(alpha = 0.65f))
                    },
                    visualTransformation = PasswordVisualTransformation(),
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
                OutlinedTextField(
                    value = uiState.realDebridApiKey,
                    onValueChange = { viewModel.updateRealDebridApiKey(it) },
                    placeholder = {
                        Text("Enter your Real-Debrid API token", color = OnSurface.copy(alpha = 0.65f))
                    },
                    visualTransformation = PasswordVisualTransformation(),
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
                    listOf("Inter", "Literata", "Roboto", "Merriweather").forEach { font ->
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

                // ── Section: Downloads ──────────────────────────
                SectionHeader("Downloads")

                ToggleSetting(
                    label = "Auto-download ready files",
                    subtitle = "Automatically save ready downloads on WiFi",
                    checked = uiState.autoDownload,
                    onCheckedChange = { viewModel.toggleAutoDownload(it) },
                )

                ToggleSetting(
                    label = "Allow mobile data downloads",
                    subtitle = "May use cellular data when auto-download is on",
                    checked = uiState.allowMobileDataDownloads,
                    onCheckedChange = { viewModel.toggleAllowMobileDataDownloads(it) },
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
