package com.forgeandfable.ui.screens.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerHigh

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onNavigateBack: () -> Unit,
) {
    val state by viewModel.playbackState.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Background)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(SurfaceContainerHigh)
                    .clickable(onClick = onNavigateBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = Primary,
                    modifier = Modifier.size(22.dp),
                )
            }
        }

        Spacer(Modifier.height(32.dp))

        ForgeCoverImage(
            url = state.coverUrl,
            fallbackEmoji = "🎧",
            fallbackLabel = state.currentTitle.ifBlank { "Now playing" },
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(16.dp)),
        )

        Spacer(Modifier.height(28.dp))

        Text(
            state.currentTitle.ifBlank { "Nothing playing" },
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            state.currentChapter.ifBlank { state.currentAuthor },
            style = MaterialTheme.typography.titleMedium,
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (state.currentChapter.isNotBlank() && state.currentAuthor.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                state.currentAuthor,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(28.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(SurfaceContainerHighest),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(state.progressFraction.coerceIn(0f, 1f))
                    .height(8.dp)
                    .background(PrimaryContainer),
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(formatTime(state.positionMs), color = OnSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            Text(formatTime(state.durationMs), color = OnSurfaceVariant, style = MaterialTheme.typography.labelSmall)
        }

        Spacer(Modifier.height(32.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerControlButton(
                Icons.Filled.SkipPrevious,
                "Previous chapter",
                enabled = state.hasChapters,
            ) { viewModel.previousChapter() }
            PlayerControlButton(Icons.Filled.Replay10, "Replay 10s") { viewModel.seekBy(-10_000L) }
            PlayerControlButton(
                imageVector = if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (state.isPlaying) "Pause" else "Play",
                large = true,
                onClick = viewModel::togglePlayPause,
            )
            PlayerControlButton(Icons.Filled.Forward10, "Forward 10s") { viewModel.seekBy(10_000L) }
            PlayerControlButton(
                Icons.Filled.SkipNext,
                "Next chapter",
                enabled = state.hasChapters,
            ) { viewModel.nextChapter() }
            PlayerControlButton(Icons.Filled.Stop, "Stop") {
                viewModel.stop()
                onNavigateBack()
            }
        }
    }
}

@Composable
private fun PlayerControlButton(
    imageVector: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    large: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(if (large) 64.dp else 48.dp)
            .clip(RoundedCornerShape(if (large) 32.dp else 24.dp))
            .background(
                when {
                    !enabled -> SurfaceContainerHighest
                    large -> Primary
                    else -> SurfaceContainerHigh
                },
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = when {
                !enabled -> OnSurfaceVariant
                large -> Background
                else -> OnSurface
            },
            modifier = Modifier.size(if (large) 34.dp else 24.dp),
        )
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000).coerceAtLeast(0)
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
