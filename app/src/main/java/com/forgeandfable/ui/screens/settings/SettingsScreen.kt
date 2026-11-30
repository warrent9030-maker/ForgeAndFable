package com.forgeandfable.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow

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

