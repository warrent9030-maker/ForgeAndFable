package com.forgeandfable.ui.screens.torbox

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error as ErrorColor
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerLow
import java.util.Locale

@Composable
fun TorBoxQueueScreen(
    viewModel: TorBoxQueueViewModel,
    onNavigateBack: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            TorBoxQueueTopBar(
                isRefreshing = uiState.isLoading,
                onNavigateBack = onNavigateBack,
                onRefresh = viewModel::refresh,
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 32.dp),
            ) {
                Text(
                    "TorBox Queue",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Live status from your TorBox torrents, Usenet, and WebDL queues.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(20.dp))

                if (uiState.error != null) {
                    MessagePanel(
                        message = uiState.error ?: "Failed to load TorBox queue",
                        isError = true,
                    )
                    Spacer(Modifier.height(16.dp))
                }

                StatusSummary(items = uiState.items)
                Spacer(Modifier.height(20.dp))

                when {
                    uiState.isLoading && uiState.items.isEmpty() -> LoadingRows()
                    uiState.items.isEmpty() && uiState.error == null -> EmptyState()
                    else -> QueueList(uiState.items)
                }
            }
        }
    }
}

@Composable
private fun TorBoxQueueTopBar(
    isRefreshing: Boolean,
    onNavigateBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButtonSurface(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "Back",
            onClick = onNavigateBack,
        )
        Spacer(Modifier.weight(1f))
        IconButtonSurface(
            icon = Icons.Filled.Refresh,
            contentDescription = "Refresh",
            enabled = !isRefreshing,
            onClick = onRefresh,
        )
    }
}

@Composable
private fun StatusSummary(items: List<TorBoxQueueStatusItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TorBoxLifecycleState.entries.forEach { state ->
            val count = items.count { it.lifecycleState == state }
            StatusSummaryRow(state = state, count = count)
        }
    }
}

@Composable
private fun StatusSummaryRow(
    state: TorBoxLifecycleState,
    count: Int,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerLow)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusIcon(state = state)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                state.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
            )
            Text(
                state.summary,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            count.toString(),
            style = MaterialTheme.typography.titleMedium,
            color = stateColor(state),
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun QueueList(items: List<TorBoxQueueStatusItem>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            QueueItemRow(item)
        }
    }
}

@Composable
private fun QueueItemRow(item: TorBoxQueueStatusItem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusIcon(state = item.lifecycleState)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SourceChip(sourceType = item.sourceType)
                Text(
                    item.name,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                item.detailLine(),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SourceChip(sourceType: TorBoxSourceType) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Primary.copy(alpha = 0.12f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = sourceType.queueSourceLabel(),
            style = MaterialTheme.typography.labelSmall,
            color = Primary,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
private fun LoadingRows() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        repeat(4) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceContainerLow),
            )
        }
    }
}

@Composable
private fun EmptyState() {
    MessagePanel(
        message = "No queued or active TorBox downloads were found.",
        isError = false,
    )
}

@Composable
private fun MessagePanel(
    message: String,
    isError: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isError) ErrorColor.copy(alpha = 0.14f) else SurfaceContainerLow)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) ErrorColor else OnSurfaceVariant,
        )
    }
}

@Composable
private fun IconButtonSurface(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(SurfaceContainerHigh)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) Primary else OnSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun StatusIcon(state: TorBoxLifecycleState) {
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(stateColor(state).copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = state.icon,
            contentDescription = state.title,
            tint = stateColor(state),
            modifier = Modifier.size(20.dp),
        )
    }
}

private fun TorBoxQueueStatusItem.detailLine(): String {
    val parts = mutableListOf(lifecycleState.title)
    rawStatus?.takeIf { it.isNotBlank() }?.let { parts += it }
    if (fileCount > 0) parts += "$fileCount file${if (fileCount == 1) "" else "s"}"
    sizeBytes?.takeIf { it > 0 }?.let { parts += formatBytes(it) }
    updatedAt?.takeIf { it.isNotBlank() }?.let { parts += "Updated $it" }
    return parts.joinToString(" • ")
}

fun TorBoxSourceType.queueSourceLabel(): String = when (this) {
    TorBoxSourceType.TORRENT -> "Torrent"
    TorBoxSourceType.USENET -> "Usenet"
    TorBoxSourceType.WEBDL -> "WebDL"
}

private fun formatBytes(bytes: Long): String {
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var index = 0
    while (value >= 1024 && index < units.lastIndex) {
        value /= 1024
        index += 1
    }
    return if (index == 0) {
        "${bytes} ${units[index]}"
    } else {
        String.format(Locale.US, "%.1f %s", value, units[index])
    }
}

private val TorBoxLifecycleState.icon: ImageVector
    get() = when (this) {
        TorBoxLifecycleState.SUBMITTED_QUEUED -> Icons.Filled.CloudQueue
        TorBoxLifecycleState.PROCESSING_DOWNLOADING -> Icons.Filled.Download
        TorBoxLifecycleState.CACHED_READY -> Icons.Filled.CloudDone
        TorBoxLifecycleState.COMPLETED -> Icons.Filled.CheckCircle
        TorBoxLifecycleState.FAILED_ERROR -> Icons.Filled.Error
    }

@Composable
private fun stateColor(state: TorBoxLifecycleState): Color =
    when (state) {
        TorBoxLifecycleState.SUBMITTED_QUEUED -> OnSurfaceVariant
        TorBoxLifecycleState.PROCESSING_DOWNLOADING -> Primary
        TorBoxLifecycleState.CACHED_READY -> PrimaryContainer
        TorBoxLifecycleState.COMPLETED -> Primary
        TorBoxLifecycleState.FAILED_ERROR -> ErrorColor
    }
