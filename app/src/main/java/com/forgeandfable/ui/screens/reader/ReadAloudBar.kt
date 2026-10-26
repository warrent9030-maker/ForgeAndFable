package com.forgeandfable.ui.screens.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.domain.player.SleepTimerPreset
import com.forgeandfable.domain.readaloud.ReadAloudState
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.WhiteOverlay10
import java.util.Locale

/** Read-aloud controls, shown above the reader pill while this book is being read aloud. */
@Composable
internal fun ReadAloudBar(
    state: ReadAloudState,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCycleRate: () -> Unit,
    onSleepTimer: (SleepTimerPreset) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(SurfaceContainer.copy(alpha = 0.94f))
            .border(1.dp, WhiteOverlay10, RoundedCornerShape(22.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BarButton(Icons.Filled.SkipPrevious, "Previous sentence", onPrevious)
        BarButton(
            if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            if (state.isPlaying) "Pause reading aloud" else "Resume reading aloud",
            onPlayPause,
            tint = Primary,
        )
        BarButton(Icons.Filled.SkipNext, "Next sentence", onNext)
        TextButton(onClick = onCycleRate) {
            Text(
                rateLabel(state.speechRate),
                style = MaterialTheme.typography.labelLarge,
                color = OnSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Box {
            var menuOpen by remember { mutableStateOf(false) }
            val timerSet = state.sleepTimerEndsAtMs != null || state.sleepTimerEndOfChapter
            BarButton(
                Icons.Filled.Bedtime,
                when {
                    state.sleepTimerEndOfChapter -> "Sleep timer: end of chapter"
                    state.sleepTimerEndsAtMs != null -> "Sleep timer on"
                    else -> "Sleep timer"
                },
                { menuOpen = true },
                tint = if (timerSet) Primary else OnSurfaceVariant,
            )
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                SLEEP_PRESETS.forEach { (label, preset) ->
                    DropdownMenuItem(
                        text = { Text(label) },
                        onClick = {
                            menuOpen = false
                            onSleepTimer(preset)
                        },
                    )
                }
            }
        }
        BarButton(Icons.Filled.Close, "Stop reading aloud", onStop)
    }
}

@Composable
private fun BarButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color = OnSurfaceVariant,
) {
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(24.dp))
    }
}

/** "1×", "1.25×", "0.75×". */
internal fun rateLabel(rate: Float): String =
    String.format(Locale.US, "%.2f", rate).trimEnd('0').trimEnd('.') + "×"

private val SLEEP_PRESETS = listOf(
    "Off" to SleepTimerPreset.Off,
    "15 minutes" to SleepTimerPreset.FixedDuration(15),
    "30 minutes" to SleepTimerPreset.FixedDuration(30),
    "45 minutes" to SleepTimerPreset.FixedDuration(45),
    "60 minutes" to SleepTimerPreset.FixedDuration(60),
    "End of chapter" to SleepTimerPreset.EndOfChapter,
)
