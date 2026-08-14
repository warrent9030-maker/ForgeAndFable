package com.forgeandfable.ui.screens.search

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceDim

@Composable
fun SearchScreen(viewModel: SearchViewModel, onNavigateBack: () -> Unit, onItemClick: (Long) -> Unit) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(Modifier.fillMaxSize().background(Background)) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().background(SurfaceDim.copy(alpha = .8f)).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onNavigateBack, modifier = Modifier.semantics { contentDescription = "Navigate back" }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Navigate back", tint = Primary)
                }
                Spacer(Modifier.width(4.dp))
                OutlinedTextField(
                    value = uiState.query,
                    onValueChange = viewModel::onQueryChanged,
                    placeholder = { Text("Search books, audiobooks…", color = OnSurfaceVariant.copy(alpha = .5f)) },
                    modifier = Modifier.weight(1f).focusRequester(focusRequester).semantics { contentDescription = "Search your library" },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { viewModel.submitSearch(); focusManager.clearFocus() }),
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Primary, unfocusedBorderColor = SurfaceContainerHighest, cursorColor = Primary),
                )
                Text("⌕", fontSize = 24.sp, modifier = Modifier.padding(start = 8.dp))
            }

            when {
                uiState.isSearching -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Searching…", color = OnSurfaceVariant) }
                uiState.query.isBlank() -> SearchHistory(
                    history = uiState.history,
                    onSelect = { viewModel.onHistorySelected(it); focusManager.clearFocus() },
                    onRemove = viewModel::removeHistory,
                    onClear = viewModel::clearHistory,
                )
                uiState.query.trim().length >= 2 -> {
                    if (uiState.localResults.isEmpty()) Box(Modifier.fillMaxSize(), Alignment.Center) {
                        ForgeEmptyState(Icons.Filled.SearchOff, "No results found", "No books in your library match \"${uiState.query.trim()}\".")
                    } else LazyVerticalGrid(
                        columns = GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
                    ) {
                        items(uiState.localResults, key = { "local_${it.id}" }) { item ->
                            SearchResultCard(item.title, item.author, item.coverUrl, "Library", { viewModel.onResultSelected(); onItemClick(item.id) })
                        }
                    }
                }
                else -> Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Enter at least 2 characters to search.", color = OnSurfaceVariant) }
            }
        }
    }
}

@Composable
private fun SearchHistory(history: List<String>, onSelect: (String) -> Unit, onRemove: (String) -> Unit, onClear: () -> Unit) {
    if (history.isEmpty()) {
        ForgeEmptyState(
            Icons.Filled.History,
            "No recent searches",
            "Your meaningful library searches will appear here on this device.",
        )
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 20.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Recent searches", style = MaterialTheme.typography.titleMedium, color = OnSurface)
            IconButton(onClick = onClear, modifier = Modifier.semantics { contentDescription = "Clear all search history" }) {
                Icon(Icons.Filled.DeleteSweep, "Clear all search history", tint = Primary)
            }
        }
        LazyColumn { items(history.size, key = { index -> history[index] }) { index ->
            val query = history[index]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onSelect(query) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Filled.History, "Recent search", tint = OnSurfaceVariant, modifier = Modifier.size(20.dp))
                Text(query, color = OnSurface, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                IconButton(onClick = { onRemove(query) }, modifier = Modifier.semantics { contentDescription = "Remove search $query" }) {
                    Icon(Icons.Filled.Close, "Remove search $query", tint = OnSurfaceVariant)
                }
            }
        } }
    }
}

@Composable
fun SearchResultCard(
    title: String,
    author: String,
    coverUrl: String?,
    badge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Clip the cover only. Rounding the whole column cuts Inter's painted
    // glyphs — even letters without descenders — and LazyRow then clips the
    // same overflow again because the author line sat flush with the card edge.
    Column(modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceContainer),
        ) {
            ForgeCoverImage(
                url = coverUrl,
                fallbackEmoji = "📖",
                fallbackLabel = title,
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(12.dp),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(80.dp)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Background.copy(alpha = .9f)),
                        ),
                    ),
            )
            if (badge != null) {
                Text(
                    badge,
                    style = MaterialTheme.typography.labelSmall,
                    color = Primary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = author,
            style = MaterialTheme.typography.bodySmall.copy(
                lineHeight = 22.sp,
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.None,
                ),
            ),
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 1.dp, bottom = 4.dp),
        )
    }
}
