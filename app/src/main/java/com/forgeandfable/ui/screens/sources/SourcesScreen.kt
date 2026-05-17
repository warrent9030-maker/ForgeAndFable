package com.forgeandfable.ui.screens.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.components.MiniPlayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Rocket
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Source
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import com.forgeandfable.ui.components.ProviderCard
import com.forgeandfable.ui.components.ProviderStatus
import com.forgeandfable.ui.components.ToggleCard
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceDim

@Composable
fun SourcesScreen(
    viewModel: SourcesViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToLibrary: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToStats: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current
    var scraperInput by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize().background(Background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 80.dp),
        ) {
            ForgeTopAppBar(
                title = "Forge & Fable",
                onSettingsClick = onNavigateToSettings,
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                // ── Sources Management Header ─────────────────────
                Text(
                    "Sources Management",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OnSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "Configure data providers and custom scrapers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
                Spacer(Modifier.height(24.dp))

                // ── TorBox toggle ─────────────────────────────────
                ToggleCard(
                    icon = Icons.Filled.Cloud,
                    title = "TorBox Connection",
                    subtitle = "Sync via external gateway",
                    isChecked = uiState.isTorBoxEnabled,
                    onCheckedChange = { viewModel.toggleTorBox(it) },
                )

                // Sync status / button
                if (uiState.isTorBoxEnabled) {
                    Spacer(Modifier.height(12.dp))

                    if (uiState.isSyncing) {
                        androidx.compose.material3.LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = Primary,
                            trackColor = SurfaceContainerHighest,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Syncing your TorBox library…",
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { viewModel.syncTorBox() }
                                .background(Primary.copy(alpha = 0.1f))
                                .padding(vertical = 10.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CloudDownload,
                                    contentDescription = "Sync",
                                    tint = Primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "Sync Now",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Primary,
                                )
                            }
                        }
                    }

                    uiState.syncResult?.let { msg ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = Primary,
                        )
                    }
                    uiState.error?.let { err ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            err,
                            style = MaterialTheme.typography.bodySmall,
                            color = com.forgeandfable.ui.theme.Error,
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))

                // ── Add Custom Scraper ──────────────────────────
                Text(
                    "Add Custom Scraper",
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = scraperInput,
                    onValueChange = { scraperInput = it },
                    placeholder = {
                        Text(
                            "Enter URL or raw JSON",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurfaceVariant.copy(alpha = 0.5f),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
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
                            "Add Provider",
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

                if (uiState.providers.isEmpty()) {
                    Text(
                        "No providers configured yet. Add one above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }

                uiState.providers.forEach { provider ->
                    ProviderCard(
                        icon = providerIcon(provider.name),
                        name = provider.name,
                        meta = metaString(provider),
                        status = when (provider.status) {
                            ScraperStatus.ACTIVE -> ProviderStatus.ACTIVE
                            ScraperStatus.ERROR -> ProviderStatus.ERROR
                            ScraperStatus.DISABLED -> ProviderStatus.DISABLED
                        },
                        onDeleteClick = { viewModel.deleteProvider(provider.id) },
                        onRefreshClick = if (provider.status == ScraperStatus.ERROR) {
                            { viewModel.retryProvider(provider.id) }
                        } else null,
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        ForgeBottomNavBar(
            selected = BottomNavDestination.SOURCES,
            onSelect = { dest ->
                when (dest) {
                    BottomNavDestination.LIBRARY -> onNavigateToLibrary()
                    BottomNavDestination.DISCOVER -> onNavigateToDiscover()
                    BottomNavDestination.STATS -> onNavigateToStats()
                    else -> { }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

private fun providerIcon(name: String) = when {
    name.contains("standard", ignoreCase = true) -> Icons.Filled.Language
    name.contains("fantasy", ignoreCase = true) -> Icons.Filled.Source
    name.contains("academic", ignoreCase = true) -> Icons.Filled.Science
    name.contains("scraper", ignoreCase = true) -> Icons.Filled.CloudDownload
    else -> Icons.Filled.Rocket
}

private fun metaString(provider: ScraperConfigEntity): String {
    val parts = mutableListOf("v${provider.version}")
    parts.add(if (provider.isDefault) "Default" else "Custom")
    if (provider.status == ScraperStatus.ERROR) {
        return provider.errorMessage ?: "Connection Failed"
    }
    return parts.joinToString(" • ")
}
