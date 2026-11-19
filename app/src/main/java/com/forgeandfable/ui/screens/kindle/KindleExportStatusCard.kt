package com.forgeandfable.ui.screens.kindle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.domain.export.KindleExportStatus
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerLow

/**
 * Card that displays the current status of a bulk Kindle export job.
 */
@Composable
fun KindleExportStatusCard(
    status: KindleExportStatus,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(SurfaceContainerLow)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when (status.state) {
                KindleExportStatus.State.QUEUED,
                KindleExportStatus.State.PREPARING,
                -> {
                    LinearProgressIndicator(
                        progress = {
                            if (status.totalBooks > 0) {
                                status.processedCount / status.totalBooks.toFloat()
                            } else 0f
                        },
                        modifier = Modifier.weight(1f),
                        color = Primary,
                    )
                }
                KindleExportStatus.State.SENDING -> {
                    Text(
                        statusTitle(status),
                        style = MaterialTheme.typography.labelLarge,
                        color = Primary,
                        modifier = Modifier.weight(1f),
                    )
                }
                KindleExportStatus.State.DONE -> {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        KINDLE_EMAIL_READY,
                        style = MaterialTheme.typography.labelLarge,
                        color = OnSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
                KindleExportStatus.State.FAILED -> {
                    Icon(
                        imageVector = Icons.Default.Error,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Export failed",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            TextButton(onClick = onDismiss) {
                Text("Dismiss", style = MaterialTheme.typography.labelLarge)
            }
        }

        if (status.state == KindleExportStatus.State.DONE) {
            Text(
                KINDLE_EMAIL_SEND_INSTRUCTION,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }

        if (status.failures.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Failed items:",
                style = MaterialTheme.typography.labelMedium,
                color = OnSurfaceVariant,
                fontWeight = FontWeight.Bold,
            )
            status.failures.take(3).forEach { failure ->
                Spacer(Modifier.height(4.dp))
                Text(
                    "• ${failure.title}: ${failure.reason}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (status.failures.size > 3) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "+${status.failures.size - 3} more",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onRetry) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Retry failed")
            }
        }

        if (status.whitelistWarning) {
            Spacer(Modifier.height(8.dp))
            val possessive = if (status.totalBooks == 1) "your" else "the"
            Text(
                "Tip: Make sure $possessive Kindle email address is whitelisted in your Amazon account settings.",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
    }
}
