package com.forgeandfable.ui.screens.kindle

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule

import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.forgeandfable.domain.export.KindleExportStatus
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.Warning

internal const val KINDLE_EMAIL_READY = "Kindle email ready"
internal const val KINDLE_EMAIL_SEND_INSTRUCTION =
    "Open the “Kindle export ready” notification to send it in your email app."

/**
 * Full-featured card that displays the current status of a bulk Kindle export job.
 *
 * Features:
 * - Visual progress indicator for every state: QUEUED, PREPARING, SENDING, DONE, FAILED
 * - Per-book failure list with specific error messages (expandable)
 * - "Retry failed" button that re-submits only failed book IDs
 * - Whitelist error notification with link to settings
 *
 * @param status Current export status snapshot.
 * @param onDismiss Called when the user taps the dismiss button.
 * @param onRetry Called when the user taps retry; caller should re-submit failed IDs.
 * @param onOpenSettings Called when the user taps the whitelist help link.
 */
@Composable
fun KindleExportProgressCard(
    status: KindleExportStatus,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp)),
        color = SurfaceContainer,
        tonalElevation = 2.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            // ── Header row: icon + title + dismiss ─────────────────────────
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusIcon(status.state)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = statusTitle(status),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = OnSurface,
                        )
                        if (!status.isComplete) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${status.processedCount} / ${status.totalBooks} books",
                                style = MaterialTheme.typography.bodySmall,
                                color = OnSurfaceVariant,
                            )
                        }
                    }
                }

                TextButton(onClick = onDismiss) {
                    Text("Dismiss", style = MaterialTheme.typography.labelLarge)
                }
            }

            Spacer(Modifier.height(12.dp))

            // ── Progress bar / indicator ───────────────────────────────────
            when (status.state) {
                KindleExportStatus.State.QUEUED -> {
                    QueuedIndicator()
                }
                KindleExportStatus.State.PREPARING -> {
                    ProgressBar(
                        processed = status.processedCount,
                        total = status.totalBooks,
                    )
                }
                KindleExportStatus.State.SENDING -> {
                    ProgressBar(
                        processed = status.totalBooks,
                        total = status.totalBooks,
                        label = "Preparing email attachments…",
                    )
                }
                KindleExportStatus.State.DONE,
                KindleExportStatus.State.FAILED -> {
                    if (status.readyCount > 0) {
                        ReadyIndicator(readyCount = status.readyCount, total = status.totalBooks)
                    } else {
                        FailedIndicator(failureCount = status.failures.size)
                    }
                }
            }

            // ── Per-book failure list ──────────────────────────────────────
            if (status.failures.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                FailureList(failures = status.failures)

                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Retry failed (${status.failures.size})")
                }
            }

            // ── Whitelist warning ──────────────────────────────────────────
            if (status.whitelistWarning) {
                Spacer(Modifier.height(12.dp))
                WhitelistBanner(onOpenSettings = onOpenSettings)
            }
        }
    }
}

// ── Status-specific indicators ──────────────────────────────────────────

@Composable
private fun QueuedIndicator() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(
            modifier = Modifier.size(20.dp),
            strokeWidth = 2.dp,
            color = OnSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "Waiting in queue…",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun ProgressBar(
    processed: Int,
    total: Int,
    label: String? = null,
) {
    val fraction = if (total > 0) processed / total.toFloat() else 0f
    Column {
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            color = Primary,
            trackColor = SurfaceContainerHigh,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = label ?: "$processed of $total prepared",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
        )
    }
}

@Composable
private fun ReadyIndicator(readyCount: Int, total: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
            tint = Primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "$readyCount / $total ready to send",
            style = MaterialTheme.typography.bodySmall,
            color = Primary,
            fontWeight = FontWeight.Medium,
        )
    }
    Spacer(Modifier.height(4.dp))
    Text(
        KINDLE_EMAIL_SEND_INSTRUCTION,
        style = MaterialTheme.typography.bodySmall,
        color = OnSurfaceVariant,
    )
}

@Composable
private fun FailedIndicator(failureCount: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Default.Error,
            contentDescription = null,
            tint = Error,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "$failureCount book(s) failed to export",
            style = MaterialTheme.typography.bodySmall,
            color = Error,
            fontWeight = FontWeight.Medium,
        )
    }
}

// ── Failure list ────────────────────────────────────────────────────────

@Composable
private fun FailureList(failures: List<KindleExportStatus.BookFailure>) {
    Column {
        Text(
            "Failed items:",
            style = MaterialTheme.typography.labelMedium,
            color = OnSurfaceVariant,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(6.dp))

        // Show up to 5 failures inline; more go into a scrollable list
        val showAll = failures.size <= 5
        val visible = if (showAll) failures else failures.take(5)

        visible.forEach { failure ->
            FailureRow(failure = failure)
            Spacer(Modifier.height(4.dp))
        }

        if (!showAll) {
            Text(
                "+${failures.size - 5} more failures",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FailureRow(failure: KindleExportStatus.BookFailure) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = Icons.Default.Error,
            contentDescription = null,
            tint = Error,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Column {
            Text(
                text = failure.title,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurface,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = failure.reason,
                style = MaterialTheme.typography.labelSmall,
                color = Error,
            )
        }
    }
}

// ── Whitelist banner ────────────────────────────────────────────────────

@Composable
private fun WhitelistBanner(onOpenSettings: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp)),
        color = SurfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                contentDescription = null,
                tint = Warning,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "Kindle whitelist required",
                    style = MaterialTheme.typography.labelMedium,
                    color = Warning,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "Amazon may block delivery. Add your Kindle email to the approved sender list.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Open Settings → Send-to-Kindle",
                    style = MaterialTheme.typography.labelMedium,
                    color = Primary,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable(onClick = onOpenSettings),
                )
            }
        }
    }
}

// ── Helpers ─────────────────────────────────────────────────────────────

@Composable
private fun StatusIcon(state: KindleExportStatus.State) {
    when (state) {
        KindleExportStatus.State.QUEUED ->
            Icon(
                imageVector = Icons.Default.Schedule,
                contentDescription = "Queued",
                tint = OnSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        KindleExportStatus.State.PREPARING ->
            CircularProgressIndicator(
                modifier = Modifier.size(24.dp),
                strokeWidth = 2.dp,
                color = Primary,
            )
        KindleExportStatus.State.SENDING ->
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Send,
                contentDescription = null,
                tint = Primary,
                modifier = Modifier.size(24.dp),
            )
        KindleExportStatus.State.DONE ->
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = Primary,
                modifier = Modifier.size(24.dp),
            )
        KindleExportStatus.State.FAILED ->
            Icon(
                imageVector = Icons.Default.Error,
                contentDescription = "Failed",
                tint = Error,
                modifier = Modifier.size(24.dp),
            )
    }
}

internal fun statusTitle(status: KindleExportStatus): String = when (status.state) {
    KindleExportStatus.State.QUEUED -> "Export queued"
    KindleExportStatus.State.PREPARING -> "Preparing books"
    KindleExportStatus.State.SENDING -> "Preparing email"
    KindleExportStatus.State.DONE,
    KindleExportStatus.State.FAILED -> if (status.readyCount > 0) KINDLE_EMAIL_READY else "Export failed"
}
