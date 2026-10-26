package com.forgeandfable.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.domain.readaloud.ReadAloudPreferences
import com.forgeandfable.domain.readaloud.ReadAloudVoice
import com.forgeandfable.ui.screens.reader.rateLabel
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest

/** Read-aloud voice and speed, with the note on which voices may use the network. */
@Composable
internal fun ReadAloudSettings(
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
) {
    var pickingVoice by remember { mutableStateOf(false) }

    Text(
        "Read aloud",
        style = MaterialTheme.typography.labelMedium,
        color = OnSurfaceVariant,
        modifier = Modifier.padding(bottom = 4.dp),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainer)
            .clickable(onClickLabel = "Choose a voice") {
                viewModel.loadReadAloudVoices()
                pickingVoice = true
            }
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text("Voice", style = MaterialTheme.typography.labelMedium, color = OnSurfaceVariant)
        Text(
            uiState.readAloudVoiceName ?: "Automatic (offline voice when available)",
            style = MaterialTheme.typography.bodyMedium,
            color = OnSurface,
        )
    }
    Spacer(Modifier.height(8.dp))
    Text(
        "Speed: ${rateLabel(uiState.readAloudRate)}",
        style = MaterialTheme.typography.labelMedium,
        color = OnSurfaceVariant,
    )
    Slider(
        value = uiState.readAloudRate,
        onValueChange = viewModel::updateReadAloudRate,
        valueRange = ReadAloudPreferences.MIN_RATE..ReadAloudPreferences.MAX_RATE,
        steps = ((ReadAloudPreferences.MAX_RATE - ReadAloudPreferences.MIN_RATE) / 0.25f).toInt() - 1,
        modifier = Modifier.fillMaxWidth(),
        colors = SliderDefaults.colors(
            thumbColor = Primary,
            activeTrackColor = Primary,
            inactiveTrackColor = SurfaceContainerHighest,
        ),
    )
    Text(
        "Forge & Fable never sends book text anywhere itself. Your phone's speech engine reads it, " +
            "and some of its voices work online, which can send the text to the engine's provider. " +
            "Voices marked Offline stay on the device; we recommend them.",
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
    )

    if (pickingVoice) {
        VoicePickerDialog(
            voices = uiState.readAloudVoices,
            selected = uiState.readAloudVoiceName,
            onSelect = { name ->
                viewModel.updateReadAloudVoice(name)
                pickingVoice = false
            },
            onDismiss = { pickingVoice = false },
        )
    }
}

@Composable
private fun VoicePickerDialog(
    voices: List<ReadAloudVoice>?,
    selected: String?,
    onSelect: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Voice") },
        text = {
            when {
                voices == null -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Primary)
                }
                voices.isEmpty() -> Text(
                    "No text-to-speech voices are available. Install or enable a speech engine in Android settings.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                else -> LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    item {
                        VoiceRow("Automatic", "An offline voice when available", selected == null) { onSelect(null) }
                    }
                    items(voices, key = { it.name }) { voice ->
                        VoiceRow(
                            title = voice.locale.displayName,
                            subtitle = "${if (voice.offline) "Offline" else "Uses the network"} · ${voice.name}",
                            selected = voice.name == selected,
                        ) { onSelect(voice.name) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

@Composable
private fun VoiceRow(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Column {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
        }
    }
}
