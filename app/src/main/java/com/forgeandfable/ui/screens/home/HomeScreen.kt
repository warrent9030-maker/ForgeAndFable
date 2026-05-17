package com.forgeandfable.ui.screens.home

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperStatus
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.components.ProviderCard
import com.forgeandfable.ui.components.ProviderStatus
import com.forgeandfable.ui.components.ToggleCard
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim

/**
 * Home / Library screen — the primary landing page.
 *
 * Rendered sections (mapped from Sources Management HTML):
 *   1. TopAppBar        – avatar, "Forge & Fable", settings
 *   2. Header           – "Sources Management" + subtitle
 *   3. TorBox toggle    – connection status card
 *   4. Add custom scraper – URL/JSON text field + "Add Provider" button
 *   5. Active Providers  – list of scraper configs with status indicators
 *   6. MiniPlayer        – floating playback tracker
 *   7. BottomNavBar      – Library / Discover / Sources / Stats
 */
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToDiscover: () -> Unit,
    onNavigateToSources: () -> Unit,
    onNavigateToStats: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()
    val focusManager = LocalFocusManager.current

    var scraperInput by remember { mutableStateOf("") }

    // Side effects
    LaunchedEffect(Unit) {
        viewModel.loadInitialData()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = 80.dp),   // room for bottom nav
        ) {
            // 1. Top App Bar
            ForgeTopAppBar(
                title = "Forge & Fable",
                onSettingsClick = onNavigateToSettings,
            )

            // Scrollable main content
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                // 2. Header
                Text(
                    text = "Sources Management",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OnSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Configure data providers and custom scrapers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )

                Spacer(Modifier.height(24.dp))

                // 3. TorBox Connection Toggle Card
                ToggleCard(
                    icon = "☁️",
                    title = "TorBox Connection",
                    subtitle = "Sync via external gateway",
                    isChecked = uiState.isTorBoxEnabled,
                    onCheckedChange = { viewModel.toggleTorBox(it) },
                )

                Spacer(Modifier.height(24.dp))

                // 4. Add Custom Scraper
                Text(
                    text = "Add Custom Scraper",
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )

                Spacer(Modifier.height(12.dp))

                // URL / JSON input
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SurfaceContainerHighest)
                        .padding(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    ) {
                        Text("🔗", fontSize = 20.sp)
                        Spacer(Modifier.width(8.dp))
                        // In production, use a TextField with proper styling
                        @Suppress("DEPRECATION")
                        androidx.compose.material3.OutlinedTextField(
                            value = scraperInput,
                            onValueChange = { scraperInput = it },
                            placeholder = {
                                Text(
                                    "Enter URL or raw JSON",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = OnSurfaceVariant.copy(alpha = 0.5f),
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 4.dp),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = OnSurface,
                            ),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Primary,
                                unfocusedBorderColor = Color.Transparent,
                                cursorColor = Primary,
                            ),
                        )
                    }
                }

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
                            text = "Add Provider",
                            style = MaterialTheme.typography.labelLarge,
                            color = SurfaceDim,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))

                // 5. Active Providers
                Text(
                    text = "Active Providers",
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                )

                Spacer(Modifier.height(12.dp))

                if (uiState.providers.isEmpty()) {
                    Text(
                        text = "No providers configured yet. Add one above.",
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

        // 6. MiniPlayer (overlays content at bottom, above nav)
        viewModel.activeProgress?.let { progress ->
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 20.dp, vertical = 4.dp),
            ) {
                // In production, resolve title from libraryItems
                MiniPlayer(
                    title = "Now Playing",
                    subtitle = "Chapter progression",
                    progressFraction = progress.progress.toFloat(),
                    isPlaying = true,
                    onPlayPauseClick = { /* toggle playback */ },
                    onReplay10Click = { /* replay 10s */ },
                )
            }
        }

        // 7. Bottom Navigation Bar
        ForgeBottomNavBar(
            selected = BottomNavDestination.LIBRARY,
            onSelect = { dest ->
                when (dest) {
                    BottomNavDestination.DISCOVER -> onNavigateToDiscover()
                    BottomNavDestination.SOURCES -> onNavigateToSources()
                    BottomNavDestination.STATS -> onNavigateToStats()
                    else -> { /* already on Library */ }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

// ─── Helpers ─────────────────────────────────────────────────────

private fun providerIcon(name: String): String = when {
    name.contains("standard", ignoreCase = true) -> "🌐"
    name.contains("fantasy", ignoreCase = true) -> "📖"
    name.contains("academic", ignoreCase = true) -> "🔬"
    name.contains("scraper", ignoreCase = true) -> "🕸️"
    else -> "📦"
}

private fun metaString(provider: ScraperConfigEntity): String {
    val parts = mutableListOf("v${provider.version}")
    parts.add(if (provider.isDefault) "Default" else "Custom")
    if (provider.status == ScraperStatus.ERROR) {
        return provider.errorMessage ?: "Connection Failed"
    }
    return parts.joinToString(" • ")
}
