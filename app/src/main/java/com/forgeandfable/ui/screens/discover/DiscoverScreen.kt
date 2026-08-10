package com.forgeandfable.ui.screens.discover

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.unit.sp
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.GenreItem
import com.forgeandfable.ui.screens.search.SearchResultCard
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.OutlineVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.Tertiary
import com.forgeandfable.ui.theme.WhiteOverlay10
import com.forgeandfable.ui.theme.WhiteOverlay5

/**
 * Discover screen — translated from the Discover HTML section.
 *
 * Sections:
 *   1. TopAppBar       – avatar, title, search button
 *   2. Featured        – horizontal snap-scroll of featured book cards
 *   3. Explore Genres  – 2×2 grid of genre cards
 *   4. Trending Now    – ranked list with covers
 *   5. New Arrivals    – 2-column grid
 *   6. MiniPlayer      – floating player
 *   7. BottomNavBar
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToBookDetail: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // Navigate when a search result is selected
    LaunchedEffect(uiState.selectedItemId) {
        uiState.selectedItemId?.let { id ->
            viewModel.clearSelectedItem()
            onNavigateToBookDetail(id)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            ForgeTopAppBar(
                title = "Forge & Fable",
                onSettingsClick = onNavigateToSettings,
                onSearchClick = onNavigateToSearch,
            )

            PullToRefreshBox(
                isRefreshing = uiState.isRefreshing,
                onRefresh = viewModel::refresh,
                modifier = Modifier.fillMaxSize(),
            ) {
                // Scrollable content — LazyColumn so off-screen sections and
                // search-result rows compose lazily instead of all up front.
                val focusManager = LocalFocusManager.current
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                ) {
                item {
                // ── Search bar (press Enter to search) ───────────────
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = { viewModel.onSearchQueryChanged(it) },
                    placeholder = {
                        Text(
                            "Search books, audiobooks…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurfaceVariant.copy(alpha = 0.5f),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
                    trailingIcon = {
                        if (uiState.searchQuery.isNotBlank()) {
                            IconButton(onClick = { viewModel.onSearchQueryChanged("") }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear search",
                                    tint = OnSurfaceVariant,
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                            viewModel.submitSearch()
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Primary,
                        unfocusedBorderColor = SurfaceContainerHighest,
                        cursorColor = Primary,
                    ),
                )

                SearchMediaFilterRow(
                    selected = uiState.searchMediaFilter,
                    onSelect = viewModel::onSearchMediaFilterChanged,
                )
                // UI UX Batch 2: make active filter explicit so users know results are scoped.
                Text(
                    text = "Showing " + when (uiState.searchMediaFilter) {
                        SearchMediaFilter.AUDIOBOOKS -> "Audiobooks"
                        SearchMediaFilter.EBOOKS -> "Ebooks"
                    } + " only",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                )
                }

                item {
                // ── Search results ───────────────────────────────
                if (uiState.searchError != null) {
                    FeedbackMessage(
                        message = uiState.searchError.orEmpty(),
                        isError = uiState.searchResults.isEmpty(),
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }

                if (uiState.searchLoading) {
                    Text(
                        "Searching…",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                } else if (uiState.searchResults.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Search Results",
                        style = MaterialTheme.typography.titleSmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    // 2-column tile grid
                    uiState.searchResults.chunked(2).forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.forEach { item ->
                                SearchResultCard(
                                    title = item.title,
                                    author = item.author,
                                    coverUrl = item.coverUrl,
                                    badge = item.source.name,
                                    onClick = { viewModel.selectSearchResult(item) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (row.size < 2) Spacer(Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                } else if (
                    uiState.searchQuery.isNotBlank() &&
                    uiState.searchResults.isEmpty() &&
                    uiState.searchError == null
                ) {
                    ForgeEmptyState(
                        icon = Icons.Filled.SearchOff,
                        title = "No results found",
                        subtitle = "Nothing matched \"${uiState.searchQuery}\". Try a different title or author.",
                    )
                }
                }

                item {
                Spacer(Modifier.height(8.dp))

                ExploreGenresSection(
                    genres = uiState.genres,
                    isLoading = uiState.genresLoading,
                    error = uiState.genresError,
                    selectedGenre = uiState.selectedGenre,
                    onGenreClick = viewModel::onGenreSelected,
                    onClear = viewModel::clearGenreSelection,
                )
                Spacer(Modifier.height(16.dp))

                if (uiState.selectedGenre != null) {
                    // uiState.selectedGenre is GenreItem? — already null-checked.
                    GenreResultsSection(
                        selectedGenre = requireNotNull(uiState.selectedGenre) {
                            "selectedGenre must be non-null here"
                        },
                        results = uiState.genreResults,
                        isLoading = uiState.genreResultsLoading,
                        error = uiState.genreResultsError,
                        hasMore = uiState.genreResultsHasMore,
                        onLoadMore = viewModel::loadMoreGenreResults,
                        onResultClick = viewModel::selectSearchResult,
                    )
                    Spacer(Modifier.height(32.dp))
                } else {

                // ── Recently Viewed ────────────────────────────────
                if (uiState.recentlyViewed.isNotEmpty()) {
                    Text(
                        "Recently Viewed",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        items(uiState.recentlyViewed, key = { it.discoverListKey() }) { item ->
                            Box(Modifier.width(112.dp)) {
                                SearchResultCard(
                                    title = item.title,
                                    author = item.author,
                                    coverUrl = item.coverUrl,
                                    badge = item.source.name,
                                    onClick = { viewModel.selectSearchResult(item) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }

                // ── Audible Popular ─────────────────────────────────
                if (uiState.topAudiobooksLoading) {
                    Text(
                        "Loading popular audiobooks…",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                } else if (uiState.topAudiobooks.isNotEmpty()) {
                    Text(
                        "Popular Audiobooks",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    uiState.topAudiobooksError?.let { message ->
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        items(uiState.topAudiobooks, key = { it.discoverListKey() }) { item ->
                            Box(Modifier.width(140.dp)) {
                                SearchResultCard(
                                    title = item.title,
                                    author = item.author,
                                    coverUrl = item.coverUrl,
                                    badge = item.source.name,
                                    onClick = { viewModel.selectSearchResult(item) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }

                // ── New Releases (from Audible) ─────────────────────
                if (uiState.newReleasesLoading) {
                    Text(
                        "Loading new releases…",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                } else if (uiState.newReleases.isNotEmpty()) {
                    Text(
                        "New Arrivals",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    uiState.newReleasesError?.let { message ->
                        Text(
                            message,
                            style = MaterialTheme.typography.bodySmall,
                            color = OnSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        items(uiState.newReleases, key = { it.discoverListKey() }) { item ->
                            Box(Modifier.width(140.dp)) {
                                SearchResultCard(
                                    title = item.title,
                                    author = item.author,
                                    coverUrl = item.coverUrl,
                                    badge = item.source.name,
                                    onClick = { viewModel.selectSearchResult(item) },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }

                Spacer(Modifier.height(32.dp))
                }
                }
                }
            }
        }
    }
}

@Composable
private fun SearchMediaFilterRow(
    selected: SearchMediaFilter,
    onSelect: (SearchMediaFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchMediaFilter.entries.forEach { filter ->
            val active = selected == filter
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) Primary else SurfaceContainerLow)
                    .clickable { onSelect(filter) }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    text = when (filter) {
                        SearchMediaFilter.AUDIOBOOKS -> "Audiobooks"
                        SearchMediaFilter.EBOOKS -> "Ebooks"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) SurfaceDim else OnSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FeedbackMessage(
    message: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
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

// ─── Featured Section (Horizontal Scroll) ────────────────────────

@Composable
private fun FeaturedSection() {
    Column {
        Text(
            text = "Featured",
            style = MaterialTheme.typography.headlineLarge,
            color = OnSurface,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp),
        ) {
            items(featuredBooks, key = { it.title }) { book ->
                FeaturedCard(book = book)
            }
        }
    }
}

private data class FeaturedBook(
    val title: String,
    val author: String,
    val badge: String,
    val badgeColor: Color,
    val coverUrl: String? = null,
    val gradient: Brush = Brush.verticalGradient(listOf(Color.Transparent, Background)),
)

private val featuredBooks = listOf(
    FeaturedBook(
        title = "The Obsidian Spire",
        author = "Elara Vance",
        badge = "Editor's Pick",
        badgeColor = Primary,
        coverUrl = "https://lh3.googleusercontent.com/aida-public/AB6AXuC73voFPg4lhDUANnK8yUAd05HwZyTca5vVr6W8kuKAoKQVgwmaUdFALd2hBEpCsLQjuBzn84vX2GrvXrTdqiCNASfazlM3OWyitUA1dEwYmAhQ3G11kQk-P3LgW0HrfvDi-GvAaDDg2ctRgbPiB1Ua37bdShCuU7I_LM8S1venhtZtWzZfmqYGBVHciIFcTTahBgQaV3ojTMCMopfFtH3qTLp1IDIbOdZuGLAm6VpoeoDbEeJQugRO5h48m4_gpI-PGCJ40c-FkxP0",
    ),
    FeaturedBook(
        title = "Atlas of the Void",
        author = "Julian Thorne",
        badge = "New Release",
        badgeColor = Primary.copy(red = 0.48f, green = 0.82f, blue = 1f),
        coverUrl = "https://lh3.googleusercontent.com/aida-public/AB6AXuBir6k3A77SWEVM90jIK1Go1c1s6JsbmdIZPxQa6oKNaS8HbqNF4l-kYw0y1ODKNDW1LovQnGkdmgpbITWne30I0evMhlvxniZtogqS6fEBCt2UzUlDtMC7j3EE45Me3JXuB_CW4kF3CCodWR5kdC_1SEa-MR0MzBc5d9VJExy5SeGfMwIrPaEPB42LxIxzUtzAyTTeW22TWdKdp3U2vkrPDk2yzAJje2K5J-9FVI9-gs2iNS35WisoQZa86xDa_XT9hc8AlX4H-CpF",
    ),
    FeaturedBook(
        title = "Echoes in Dust",
        author = "M.K. Sterling",
        badge = "Trending",
        badgeColor = Tertiary,
    ),
)

/** Stable identity for remote results, whose Room id is usually still zero. */
private fun LibraryItemEntity.discoverListKey(): String =
    if (id > 0L) "library:$id" else "${source.name}:$sourceId"

@Composable
private fun FeaturedCard(book: FeaturedBook) {
    Box(
        modifier = Modifier
            .width(260.dp)
            .aspectRatio(2f / 3f)
            .clip(RoundedCornerShape(16.dp))
            .background(SurfaceContainerHigh)
            .clickable { /* navigate to detail */ },
    ) {
        // Cover image fills the card
        ForgeCoverImage(
            url = book.coverUrl,
            fallbackEmoji = "📖",
            fallbackLabel = book.title,
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(0.dp),
        )

        // Decorative gradient overlay (always on top of the image)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(book.gradient),
        )

        // Content at bottom
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(16.dp),
        ) {
            Text(
                text = book.badge,
                style = MaterialTheme.typography.labelMedium,
                color = book.badgeColor,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = book.title,
                style = MaterialTheme.typography.headlineMedium,
                color = OnSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = book.author,
                style = MaterialTheme.typography.bodyMedium,
                color = OnSurfaceVariant,
            )
        }
    }
}

// ─── Explore Genres (dropdown) ──────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExploreGenresSection(
    genres: List<GenreItem>,
    isLoading: Boolean,
    error: String?,
    selectedGenre: GenreItem?,
    onGenreClick: (GenreItem) -> Unit,
    onClear: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = "Explore Genres",
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
        )
        Spacer(Modifier.height(12.dp))

        error?.let { message ->
            FeedbackMessage(
                message = message,
                isError = false,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (isLoading && genres.isEmpty()) {
            Text(
                "Loading genres…",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
            return@Column
        }

        ExposedDropdownMenuBox(
            expanded = expanded,
            onExpandedChange = { expanded = it },
        ) {
            OutlinedTextField(
                value = selectedGenre?.label ?: "Choose a genre",
                onValueChange = {},
                readOnly = true,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    color = if (selectedGenre != null) OnSurface
                    else OnSurfaceVariant.copy(alpha = 0.5f),
                ),
                modifier = Modifier
                    .menuAnchor(MenuAnchorType.PrimaryNotEditable, enabled = true)
                    .fillMaxWidth(),
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selectedGenre != null) {
                            IconButton(onClick = onClear) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Clear genre selection",
                                    tint = OnSurfaceVariant,
                                )
                            }
                        }
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Primary,
                    unfocusedBorderColor = SurfaceContainerHighest,
                    cursorColor = Primary,
                ),
            )

            ExposedDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                modifier = Modifier.heightIn(max = 420.dp),
            ) {
                genres.forEach { genre ->
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = genre.label,
                                style = MaterialTheme.typography.bodyMedium,
                                color = OnSurface,
                            )
                        },
                        onClick = {
                            onGenreClick(genre)
                            expanded = false
                        },
                        trailingIcon = {
                            if (selectedGenre?.subject == genre.subject) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = Primary,
                                )
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun GenreResultsSection(
    selectedGenre: GenreItem,
    results: List<com.forgeandfable.data.local.entity.LibraryItemEntity>,
    isLoading: Boolean,
    error: String?,
    hasMore: Boolean,
    onLoadMore: () -> Unit,
    onResultClick: (com.forgeandfable.data.local.entity.LibraryItemEntity) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        error?.let { message ->
            FeedbackMessage(
                message = message,
                isError = results.isEmpty(),
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (isLoading && results.isEmpty()) {
            Text(
                "Loading ${selectedGenre.label}…",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }

        if (!isLoading && results.isEmpty() && error == null) {
            ForgeEmptyState(
                icon = Icons.Filled.SearchOff,
                title = "No results found",
                subtitle = "Nothing turned up for '${selectedGenre.label}'. Try another genre.",
            )
        }

        results.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                row.forEach { item ->
                    SearchResultCard(
                        title = item.title,
                        author = item.author,
                        coverUrl = item.coverUrl,
                        badge = item.source.name,
                        onClick = { onResultClick(item) },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (row.size < 2) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
        }

        if (hasMore || (isLoading && results.isNotEmpty())) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(SurfaceContainerLow)
                    .clickable(enabled = !isLoading, onClick = onLoadMore),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (isLoading) "Loading…" else "Load More",
                    style = MaterialTheme.typography.labelLarge,
                    color = OnSurface,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

// ─── Trending Now (Ranked List) ─────────────────────────────────

private data class TrendingItem(
    val rank: Int,
    val title: String,
    val author: String,
    val coverUrl: String? = null,
    val coverColor: Color = SurfaceContainerHigh,
)

private val trendingItems = listOf(
    TrendingItem(1, "The Name of the Wind", "Patrick Rothfuss",
        coverUrl = "https://lh3.googleusercontent.com/aida-public/AB6AXuB4fiL57Ur5ALN8_xsxQGjOlutFg9u0hFV7WOXmg7cUs_p9Bjk9-KGzEMUVKD4pv4vov9rtKJBbuT7u3yzGo43zOb_7jUqMP-KWRKg8VH5uf6y_eD50nmCINAQShARNESUx899PQA7eEeJ0bVNRbXtteuE3ngv0ZkAcx-G2Twqf2wYXueJqNcDPK1ElvLgIgJABPOBpe8PURgla1rHzLiMIt5ZmAUL55pWqZZwH0An3kKCWan6CFn2Eci6bxljhzvg0Kan9NMya1RcT"),
    TrendingItem(2, "Locke Lamora", "Scott Lynch",
        coverUrl = "https://lh3.googleusercontent.com/aida-public/AB6AXuB0FeoitfdQXQQW-ZorWA1_aqrUWhhHN3TR8yi2b8r1S_q96-dbP53IMGfVDmplzm_DQkycy53bcFRXSBcZxOawAJB2XJbcDYy9Rt9CAYaBRole8KPOXqEP5_ojfE8ljY7EfZ0XTrU0T6pfpbXRWLVXDo4ygFmB6GrbnJ5YdYEx-Qs783zFdbLjWnqQHYQSvLL6JhQFdWLKgPE4rGV_BD7NVZ9J2UqnAV3t-x-sM_c_wWTimX8VHllfYy6FBNmwq8prqXxD2gu-LsAm"),
    TrendingItem(3, "The Blade Itself", "Joe Abercrombie"),
)

@Composable
private fun TrendingNowSection() {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = "Trending Now",
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
        )
        Spacer(Modifier.height(12.dp))

        trendingItems.forEach { item ->
            TrendingRow(item = item)
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun TrendingRow(item: TrendingItem) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { /* open detail */ }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Rank number
        Text(
            text = "${item.rank}",
            style = MaterialTheme.typography.displayLarge,
            color = OutlineVariant.copy(alpha = 0.3f),
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(32.dp),
        )

        Spacer(Modifier.width(12.dp))

        // Cover image
        ForgeCoverImage(
            url = item.coverUrl,
            fallbackEmoji = "📖",
            fallbackLabel = item.title,
            modifier = Modifier
                .width(48.dp)
                .height(64.dp),
        )

        Spacer(Modifier.width(12.dp))

        Column(Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.author,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        Box(
            modifier = Modifier
                .size(32.dp)
                .clickable { /* bookmark */ },
            contentAlignment = Alignment.Center,
        ) {
            Text("🔖", fontSize = 16.sp)
        }
    }
}

// ─── New Arrivals (2-column grid) ───────────────────────────────

private data class NewArrival(
    val title: String,
    val author: String,
    val coverUrl: String? = null,
)

private val newArrivals = listOf(
    NewArrival("Words of Radiance", "Brandon Sanderson",
        coverUrl = "https://lh3.googleusercontent.com/aida-public/AB6AXuBPwYgZ_3TD3SsoO-qx1_4SXq3a35J3DMDK9mPsn1I4cRPuKhdw09YR8FqM_10wnmDiMwu7DB48Fr2I7g5REDLJm-KL7G2mfo_Kog9mf0U97WBpBC0pSaiFkhxFy2V_o9h2jL0ny2NxDVHdOpaFL_rPilIXcs-oeChmgKvjfr6tV0qV_GnKm2CCBgeYCKhVmxtb7_pQEs2PrkXVnYxSgGCJTtzHuBUPMnmi-9ZyNDA9Vgc2Dl-KIKfRFqDLbTcNekmHjdG3_ENdBSCr"),
    NewArrival("The Dragon Reborn", "Robert Jordan"),
    NewArrival("A Memory of Light", "Robert Jordan"),
    NewArrival("The Final Empire", "Brandon Sanderson"),
)

@Composable
private fun NewArrivalsSection() {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = "New Arrivals",
                style = MaterialTheme.typography.headlineSmall,
                color = OnSurface,
            )
            Text(
                text = "View All",
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                modifier = Modifier.clickable { /* navigate */ },
            )
        }
        Spacer(Modifier.height(12.dp))

        // 2-column grid
        newArrivals.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                row.forEach { arrival ->
                    NewArrivalCard(arrival = arrival, modifier = Modifier.weight(1f))
                }
                if (row.size < 2) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun NewArrivalCard(arrival: NewArrival, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.clickable { /* open detail */ },
    ) {
        // Cover area (2:3 aspect) with Coil loading
        ForgeCoverImage(
            url = arrival.coverUrl,
            fallbackEmoji = "📖",
            fallbackLabel = arrival.title,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f),
            shape = RoundedCornerShape(12.dp),
        )

        Spacer(Modifier.height(8.dp))

        // UI UX Batch 2: titles get 2 lines so longer names like
        // "He Who Fights with Monsters" don't all show as ellipsis. Author
        // stays single-line since it's always short.
        Text(
            text = arrival.title,
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = arrival.author,
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
