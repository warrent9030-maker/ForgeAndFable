package com.forgeandfable.ui.screens.home

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.theme.OnPrimary
import com.forgeandfable.ui.theme.OnSecondaryContainer
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.OnTertiaryContainer
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SecondaryContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.SurfaceVariant
import com.forgeandfable.ui.theme.TertiaryContainer
import java.util.Locale

@Composable
internal fun TorBoxInboxSection(
    uiState: LibraryUiState,
    onAdd: (DebridInboxItem) -> Unit,
    onMediaTypeFilter: (MediaType?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onConnectProvider: () -> Unit,
) {
    if (!uiState.torBoxInboxEnabled) {
        InboxDisconnectedState(onConnectProvider = onConnectProvider)
        return
    }

    // UI UX Batch 2: open by default when there are unhandled items, so the
    // user can't miss pending inbox content. Collapsed only when truly empty.
    //
    // `rememberSaveable` is keyed on nothing here — re-keying on `hasItems`
    // churns the saved bundle on every inbox update. The empty → non-empty
    // transition is handled by the LaunchedEffect below.
    val hasItems = uiState.torBoxInboxItems.isNotEmpty()
    var expanded by rememberSaveable { mutableStateOf(hasItems) }
    LaunchedEffect(hasItems) {
        if (hasItems) expanded = true
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        // UI UX Batch 9: dropped the gold accent border and tinted
        // background. The Inbox card used to anchor itself with a gold
        // border so users wouldn't forget about pending items when it
        // was a section on a busy page. Now that the inbox has its own
        // tab (with a count badge), the card-level emphasis is redundant.
        // Plain surface, same as any other content card.
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
            contentColor = OnSurface,
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                "USER SOURCE INBOX",
                style = MaterialTheme.typography.labelSmall,
                color = Primary,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "Debrid Inbox",
                            style = MaterialTheme.typography.titleLarge,
                            color = OnSurface,
                        )
                        // UI UX Batch 9: pending count shown as plain text. Previously
                        // wrapped in a gold Surface pill for emphasis — the
                        // tab badge already shows the count, so the in-card
                        // pill is redundant.
                        if (hasItems) {
                            Text(
                                "${uiState.torBoxInboxItems.size} new",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnSurfaceVariant,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Book and audiobook items available to add to your library.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurface.copy(alpha = 0.7f),
                    )
                }
                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (expanded) "Collapse Debrid Inbox" else "Expand Debrid Inbox",
                        tint = OnSurfaceVariant,
                    )
                }
            }

            if (expanded) {
                Spacer(Modifier.height(12.dp))
                when {
                    uiState.torBoxInboxLoading -> {
                        Text(
                            "Loading debrid inbox...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurface.copy(alpha = 0.7f),
                        )
                    }
                    uiState.torBoxInboxError != null -> {
                        Text(
                            uiState.torBoxInboxError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    uiState.torBoxInboxItems.isNotEmpty() -> {
                        // ── Search field ───────────────────────
                        OutlinedTextField(
                            value = uiState.inboxSearchQuery,
                            onValueChange = onSearchQueryChange,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Search inbox...", color = OnSurface.copy(alpha = 0.5f)) },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = "Search", tint = OnSurface.copy(alpha = 0.5f))
                            },
                            trailingIcon = {
                                if (uiState.inboxSearchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search", tint = OnSurface.copy(alpha = 0.5f))
                                    }
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceContainerLow,
                                unfocusedContainerColor = SurfaceContainerLow,
                                focusedBorderColor = Primary,
                                unfocusedBorderColor = OnSurface.copy(alpha = 0.2f),
                                focusedTextColor = OnSurface,
                                unfocusedTextColor = OnSurface,
                                cursorColor = Primary,
                            ),
                            shape = RoundedCornerShape(8.dp),
                        )
                        Spacer(Modifier.height(10.dp))

                        // ── Media type filter chips ───────────
                        val filters = listOf(
                            null to "All",
                            MediaType.EBOOK to "Ebook",
                            MediaType.AUDIOBOOK to "Audio",
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            filters.forEach { (type, label) ->
                                val selected = uiState.inboxMediaTypeFilter == type
                                Surface(
                                    color = if (selected) Primary else SurfaceContainerHigh,
                                    contentColor = if (selected) OnPrimary else OnSurface.copy(alpha = 0.8f),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable { onMediaTypeFilter(type) }
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))

                        // ── Filtered results ──────────────────
                        val filteredItems = uiState.filteredInboxItems
                        if (filteredItems.isEmpty()) {
                            Text(
                                "No items match your filters.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnSurface.copy(alpha = 0.5f),
                            )
                        } else {
                            filteredItems.forEach { torrent ->
                                TorBoxInboxRow(
                                    item = torrent,
                                    added = uiState.torBoxAddedItemId == torrent.id,
                                    onAdd = { onAdd(torrent) },
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    Spacer(Modifier.height(24.dp))
}

@Composable
private fun InboxDisconnectedState(onConnectProvider: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(SurfaceContainerLow)
            .border(
                width = 1.dp,
                color = OnSurface.copy(alpha = 0.12f),
                shape = RoundedCornerShape(14.dp),
            )
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Outlined.Inbox,
            contentDescription = null,
            tint = Primary,
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "No debrid provider connected",
            style = MaterialTheme.typography.titleSmall,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Add a TorBox or Real-Debrid key in Sources and the books and audiobooks in your account will show up here, ready to add.",
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Primary,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(onClick = onConnectProvider),
        ) {
            Text(
                "Open Sources",
                style = MaterialTheme.typography.labelMedium,
                color = OnPrimary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
    Spacer(Modifier.height(24.dp))
}

@Composable
internal fun TorBoxInboxRow(
    item: DebridInboxItem,
    added: Boolean,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerLow)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                item.name,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    color = SurfaceVariant,
                    contentColor = OnSurfaceVariant,
                    shape = RoundedCornerShape(6.dp),
                ) {
                    Text(
                        item.displaySource,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                // Media type badge
                val inferredType = item.inferredMediaType
                if (inferredType != null) {
                    val typeLabel = if (inferredType == MediaType.AUDIOBOOK) "Audio" else "Ebook"
                    val badgeColor = if (inferredType == MediaType.AUDIOBOOK) TertiaryContainer else SecondaryContainer
                    val badgeContent = if (inferredType == MediaType.AUDIOBOOK) OnTertiaryContainer else OnSecondaryContainer
                    Surface(
                        color = badgeColor,
                        contentColor = badgeContent,
                        shape = RoundedCornerShape(6.dp),
                    ) {
                        Text(
                            typeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
                if (item.size != null) {
                    Text(
                        formatSize(item.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OnSurface.copy(alpha = 0.7f),
                    )
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(if (added) PrimaryContainer else SurfaceVariant)
                .clickable(enabled = !added, onClick = onAdd)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                if (added) "Added" else "Add & Download",
                style = MaterialTheme.typography.labelMedium,
                color = if (added) SurfaceDim else OnSurface,
            )
        }
    }
}

internal fun formatSize(bytes: Long?): String {
    if (bytes == null) return ""
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var size = bytes.toDouble()
    var unitIndex = 0
    while (size >= 1024 && unitIndex < units.size - 1) {
        size /= 1024
        unitIndex++
    }
    return String.format(Locale.US, "%.1f %s", size, units[unitIndex])
}
