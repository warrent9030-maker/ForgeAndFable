package com.forgeandfable.ui.screens.sources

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.ui.components.ForgeTopAppBar
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Rocket
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Source
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import com.forgeandfable.ui.components.ProviderCard
import com.forgeandfable.ui.components.ProviderStatus
import com.forgeandfable.ui.components.ToggleCard
import androidx.hilt.navigation.compose.hiltViewModel
import com.forgeandfable.ui.screens.settings.RealDebridProviderSection
import com.forgeandfable.ui.screens.settings.SettingsGroupHeader
import com.forgeandfable.ui.screens.settings.SettingsViewModel
import com.forgeandfable.ui.screens.settings.TorBoxProviderSection
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SourcesScreen(
    viewModel: SourcesViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToTorBoxQueue: () -> Unit,
    onNavigateToRealDebridQueue: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Provider credentials moved here from Settings; they are still owned by
    // SettingsViewModel, which is the single writer for those keys.
    val settingsViewModel: SettingsViewModel = hiltViewModel()
    val settingsState by settingsViewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(settingsState.saveSuccess) {
        if (settingsState.saveSuccess) {
            kotlinx.coroutines.delay(2000)
            settingsViewModel.clearSaveConfirmation()
        }
    }
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    var scraperInput by remember { mutableStateOf("") }
    var pendingDeleteProvider by remember { mutableStateOf<ScraperConfigEntity?>(null) }

    LaunchedEffect(uiState.successMessage) {
        if (uiState.successMessage?.startsWith("Added ") == true) {
            scraperInput = ""
        }
    }

    // `deletedProviderMessage` is excluded here: while a deletion is pending, the ViewModel
    // owns its own undo-window timer and clears the message itself when that window commits
    // or is undone, so its "Undo" affordance stays up for the full window rather than the
    // fixed 4s given to ordinary status messages.
    LaunchedEffect(uiState.successMessage, uiState.error, uiState.inputError) {
        if (uiState.successMessage != null ||
            uiState.error != null ||
            uiState.inputError != null
        ) {
            kotlinx.coroutines.delay(4000)
            viewModel.clearMessages()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            ForgeTopAppBar(
                title = "Sources",
                onSettingsClick = onNavigateToSettings,
            )

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 20.dp)
                        .padding(top = 8.dp, bottom = 24.dp),
                ) {
                // ── Sources Management Header ─────────────────────
                Text(
                    "Sources & providers",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Everything about a provider — key, toggle, health — lives here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )

                // ── Debrid credentials ────────────────────────────
                // These used to live in Settings while the queues lived here,
                // so a provider was configured in one screen and used in
                // another. Same SettingsViewModel, same save path — only the
                // screen they appear on changes.
                SettingsGroupHeader("Debrid providers")
                TorBoxProviderSection(uiState = settingsState, viewModel = settingsViewModel)
                Spacer(Modifier.height(20.dp))
                RealDebridProviderSection(uiState = settingsState, viewModel = settingsViewModel)
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = settingsViewModel::saveSettings,
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    enabled = !settingsState.isSaving &&
                        !settingsState.isTestingTorBoxConnection &&
                        !settingsState.isTestingRealDebridConnection,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PrimaryContainer,
                        contentColor = SurfaceDim,
                    ),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text(
                        text = when {
                            settingsState.isSaving -> "Saving…"
                            settingsState.saveSuccess -> "Saved"
                            else -> "Save provider keys"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                SettingsGroupHeader("Providers")

                // ── TorBox toggle ─────────────────────────────────
                ToggleCard(
                    icon = Icons.Filled.Cloud,
                    title = "TorBox Connection",
                    subtitle = "Browse & add from your TorBox library",
                    isChecked = uiState.isTorBoxEnabled,
                    onCheckedChange = { viewModel.toggleTorBox(it) },
                )
                if (uiState.isTorBoxEnabled) {
                    Spacer(Modifier.height(10.dp))
                    TorBoxQueueCard(
                        enabled = uiState.isTorBoxEnabled,
                        onClick = onNavigateToTorBoxQueue,
                    )
                }
                Spacer(Modifier.height(24.dp))

                // ── Real-Debrid toggle ─────────────────────────────
                ToggleCard(
                    icon = Icons.Filled.CloudDownload,
                    title = "Real-Debrid Connection",
                    subtitle = "Browse & add from your Real-Debrid library",
                    isChecked = uiState.isRealDebridEnabled,
                    onCheckedChange = { viewModel.toggleRealDebrid(it) },
                )
                if (uiState.isRealDebridEnabled) {
                    Spacer(Modifier.height(10.dp))
                    RealDebridQueueCard(
                        enabled = uiState.isRealDebridEnabled,
                        onClick = onNavigateToRealDebridQueue,
                    )
                }
                Spacer(Modifier.height(24.dp))

                SourcesFeedback(
                    error = uiState.error ?: uiState.inputError,
                    success = if (uiState.pendingDeleteProviderId != null) {
                        uiState.deletedProviderMessage
                    } else {
                        uiState.successMessage
                    },
                    onUndoClick = if (uiState.pendingDeleteProviderId != null) {
                        viewModel::undoDeleteProvider
                    } else {
                        null
                    },
                )
                if (uiState.error != null ||
                    uiState.inputError != null ||
                    uiState.successMessage != null ||
                    uiState.deletedProviderMessage != null
                ) {
                    Spacer(Modifier.height(16.dp))
                }

                // ── Add Custom Scraper ──────────────────────────
                Text(
                    "Add Custom API Source",
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = scraperInput,
                    onValueChange = {
                        scraperInput = it
                        if (uiState.inputError != null) viewModel.clearMessages()
                    },
                    placeholder = {
                        Text(
                            "Enter URL or raw JSON",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurface.copy(alpha = 0.65f),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    isError = uiState.inputError != null,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Primary,
                        unfocusedBorderColor = SurfaceContainerHighest,
                        cursorColor = Primary,
                    ),
                )
                Spacer(Modifier.height(12.dp))

                // Add Provider button
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(PrimaryContainer)
                        .clickable(enabled = !uiState.isAddingProvider) {
                            focusManager.clearFocus()
                            viewModel.addProvider(scraperInput)
                        }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Text("➕", fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (uiState.isAddingProvider) "Adding Provider…" else "Add Provider",
                            style = MaterialTheme.typography.labelLarge,
                            color = SurfaceDim,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))

                // ── Active Providers list ─────────────────────────
                Text(
                    "Active Providers",
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))

                val canSync = uiState.providers.any { it.isActive }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (canSync) SurfaceContainerLow else SurfaceContainer)
                        .clickable(enabled = canSync) { viewModel.syncNow() }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        if (canSync) "Sync Now" else "Add an active provider to sync",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canSync) OnSurface else OnSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "Test checks a small sample query to verify the source responds. Sync Now only uses browse feeds; search-only sources cannot populate the library from a search.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )

                if (uiState.providers.isEmpty()) {
                    Text(
                        "No providers configured yet. Add one above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurface.copy(alpha = 0.7f),
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }

                uiState.providers.forEach { provider ->
                    val healthUi = SourceHealthStatusMapper.map(
                        provider = provider,
                        testState = uiState.providerTestStates[provider.id],
                    )
                    ProviderCard(
                        icon = providerIcon(provider.name),
                        name = provider.name,
                        meta = metaString(provider, healthUi),
                        status = healthUi.toProviderStatus(),
                        healthLabel = healthUi.label,
                        onDeleteClick = { pendingDeleteProvider = provider },
                        onRefreshClick = if (provider.status == ScraperStatus.ERROR) {
                            { viewModel.retryProvider(provider.id) }
                        } else null,
                        onTestClick = if (healthUi.canTest) {
                            { viewModel.testProvider(provider.id) }
                        } else null,
                    )
                    Spacer(Modifier.height(8.dp))
                }
                }
            }
        }

        uiState.pendingProviderPreview?.let { provider ->
            AlertDialog(
                onDismissRequest = viewModel::dismissProviderPreview,
                title = { Text("Review source") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            provider.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = OnSurface,
                        )
                        if (provider.description.isNotBlank()) {
                            Text(provider.description, color = OnSurfaceVariant)
                        }
                        Text(
                            "The source configuration passed format checks but is not saved yet. Its content and permissions have not been verified. Add it only if you trust its provider and requested permissions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                        )
                        provider.sourceUrl?.let { url ->
                            Text(
                                url,
                                style = MaterialTheme.typography.labelSmall,
                                color = OnSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = viewModel::confirmProviderPreview,
                        enabled = !uiState.isAddingProvider,
                    ) {
                        Text(if (uiState.isAddingProvider) "Adding…" else "Add source")
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissProviderPreview) {
                        Text("Cancel")
                    }
                },
                containerColor = SurfaceContainer,
                titleContentColor = OnSurface,
                textContentColor = OnSurfaceVariant,
            )
        }

        pendingDeleteProvider?.let { provider ->
            ConfirmDeleteSourceDialog(
                providerName = provider.name,
                onDismiss = { pendingDeleteProvider = null },
                onConfirm = {
                    viewModel.deleteProvider(provider.id)
                    pendingDeleteProvider = null
                },
            )
        }
    }
}

@Composable
private fun ConfirmDeleteSourceDialog(
    providerName: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Delete source?",
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Text(
                "Remove $providerName from Sources? You can add it again later from its URL or JSON.",
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    "Delete",
                    color = Error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "Cancel",
                    color = OnSurfaceVariant,
                )
            }
        },
        containerColor = SurfaceContainer,
        titleContentColor = OnSurface,
        textContentColor = OnSurfaceVariant,
    )
}

@Composable
private fun TorBoxQueueCard(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainerHighest)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.CloudQueue,
                contentDescription = "TorBox Queue",
                tint = if (enabled) Primary else OnSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "TorBox Queue & Downloads",
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) OnSurface else OnSurfaceVariant,
            )
            Text(
                text = if (enabled) {
                    "View submitted, processing, ready, completed, and failed items"
                } else {
                    "Enable TorBox to view queue status"
                },
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RealDebridQueueCard(
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainerLow)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainerHighest)
                .padding(4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Filled.CloudDownload,
                contentDescription = "Real-Debrid Queue",
                tint = if (enabled) Primary else OnSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = "Real-Debrid Queue & Downloads",
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) OnSurface else OnSurfaceVariant,
            )
            Text(
                text = if (enabled) {
                    "View submitted, processing, ready, completed, and failed items"
                } else {
                    "Enable Real-Debrid to view queue status"
                },
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SourcesFeedback(
    error: String?,
    success: String?,
    onUndoClick: (() -> Unit)? = null,
) {
    val message = error ?: success ?: return
    val isError = error != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isError) Error.copy(alpha = 0.14f) else SurfaceContainerLow)
            .padding(start = 14.dp, end = if (onUndoClick != null) 4.dp else 14.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) Error else Primary,
            modifier = Modifier.weight(1f),
        )
        if (onUndoClick != null) {
            TextButton(onClick = onUndoClick) {
                Text(
                    "Undo",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = Primary,
                )
            }
        }
    }
}

private fun providerIcon(name: String) = when {
    name.contains("standard", ignoreCase = true) -> Icons.Filled.Language
    name.contains("fantasy", ignoreCase = true) -> Icons.Filled.Source
    name.contains("academic", ignoreCase = true) -> Icons.Filled.Science
    name.contains("scraper", ignoreCase = true) -> Icons.Filled.CloudDownload
    else -> Icons.Filled.Rocket
}

private fun SourceHealthUi.toProviderStatus(): ProviderStatus = when (status) {
    SourceHealthStatus.TESTING -> ProviderStatus.TESTING
    SourceHealthStatus.HEALTHY -> ProviderStatus.ACTIVE
    SourceHealthStatus.WARNING -> ProviderStatus.WARNING
    SourceHealthStatus.ERROR -> ProviderStatus.ERROR
    SourceHealthStatus.DISABLED -> ProviderStatus.DISABLED
}

private fun metaString(provider: ScraperConfigEntity, healthUi: SourceHealthUi): String {
    if (healthUi.status != SourceHealthStatus.HEALTHY || healthUi.message != "Ready to search") {
        return healthUi.message
    }
    val parts = mutableListOf("v${provider.version}")
    parts.add(if (provider.isDefault) "Default" else "Custom")
    return parts.joinToString(" • ")
}
