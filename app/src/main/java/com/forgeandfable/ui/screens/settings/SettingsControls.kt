package com.forgeandfable.ui.screens.settings

import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.unit.dp
import com.forgeandfable.domain.player.AudiobookDeliveryPreference
import com.forgeandfable.domain.player.PlaybackControlPolicy
import com.forgeandfable.domain.player.BedtimeTimerPolicy
import com.forgeandfable.domain.player.BedtimeTimerSettings
import com.forgeandfable.domain.player.PlaybackUx
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import java.util.Locale

@Composable
internal fun AudiobookDeliveryPreferenceSetting(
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
internal fun PlaybackIntervalSetting(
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
internal fun SectionHeader(title: String) {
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
internal fun ToggleSetting(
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
internal fun BedtimeTimerSetting(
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

internal fun bedtimeLengthLabel(length: Int): String =
    if (length == BedtimeTimerSettings.END_OF_CHAPTER) "end of chapter" else "$length min"

/** A time of day in half-hour steps, as minutes after midnight. */
@Composable
internal fun MinutePicker(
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
internal fun HourPicker(
    label: String,
    selectedHour: Int,
    onHourSelected: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = String.format(Locale.US, "%02d:00", selectedHour)
    Box {
        Text(
            text = selectedText,
            style = MaterialTheme.typography.bodyMedium,
            color = Primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(SurfaceContainerHighest)
                .semantics { contentDescription = "$label $selectedText" }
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

internal const val PICKER_STEP_MINUTES = 30

internal val MenuRowHeight = 48.dp

/** Which half-hour row a time falls in. */
internal fun pickerSlot(minute: Int): Int = (minute.coerceIn(0, 24 * 60 - 1)) / PICKER_STEP_MINUTES

/** How far to scroll the time menu so [minute]'s row shows with one row above it. */
internal fun pickerScrollOffset(minute: Int, rowPx: Int): Int = ((pickerSlot(minute) - 1).coerceAtLeast(0)) * rowPx
