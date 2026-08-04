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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.forgeandfable.data.repository.GenreItem
import com.forgeandfable.ui.screens.search.SearchResultCard
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.components.ForgeShimmerPlaceholder
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim

/**
 * Discover screen — catalog browse + search.
 *
 * Sections:
 *   1. TopAppBar + search + media filter pills
 *   2. Search results (when querying)
 *   3. Explore Genres — horizontal genre chips + browse results
 *   4. Recently Viewed / Popular / New Arrivals (filter-aware landing)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToBookDetail: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val landing = resolveDiscoverLandingRows(
        filter = uiState.searchMediaFilter,
        audiobookPopular = uiState.audiobookPopular,
        ebookPopular = uiState.ebookPopular,
        audiobookNewReleases = uiState.audiobookNewReleases,
        ebookNewReleases = uiState.ebookNewReleases,
        audiobookHighlyRated = uiState.audiobookHighlyRated,
        ebookHighlyRated = uiState.ebookHighlyRated,
        recommended = uiState.recommended,
        moreLikeThis = uiState.moreLikeThis,
        continueSeries = uiState.continueSeries,
        personalization = uiState.personalization,
    )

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
                title = "Discover",
                onSettingsClick = onNavigateToSettings,
                onSearchClick = null,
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
                            landing.searchPlaceholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = OnSurfaceVariant.copy(alpha = 0.5f),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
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
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Search Results",
                        style = MaterialTheme.typography.titleSmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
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
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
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
                Spacer(modifier = Modifier.height(4.dp))

                ExploreGenresSection(
                    genres = uiState.genres,
                    isLoading = uiState.genresLoading,
                    error = uiState.genresError,
                    selectedGenre = uiState.selectedGenre,
                    onGenreClick = viewModel::onGenreSelected,
                    onClear = viewModel::clearGenreSelection,
                )
                Spacer(modifier = Modifier.height(12.dp))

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
                    Spacer(modifier = Modifier.height(20.dp))
                } else {

                // ── Recently Viewed ────────────────────────────────
                if (uiState.recentlyViewed.isNotEmpty()) {
                    Text(
                        "Recently Viewed",
                        style = MaterialTheme.typography.titleMedium,
                        color = OnSurface,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        items(uiState.recentlyViewed) { item ->
                            Box(Modifier.width(104.dp)) {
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
                    Spacer(modifier = Modifier.height(16.dp))
                }

                DiscoverCarouselSection(
                    title = landing.recommendedTitle,
                    items = landing.recommended,
                    isLoading = uiState.recommendedLoading,
                    onItemClick = viewModel::selectSearchResult,
                )
                DiscoverCarouselSection(
                    title = landing.moreLikeTitle,
                    items = landing.moreLikeThis,
                    isLoading = uiState.moreLikeLoading,
                    onItemClick = viewModel::selectSearchResult,
                )
                DiscoverCarouselSection(
                    title = landing.continueSeriesTitle,
                    items = landing.continueSeries,
                    isLoading = uiState.continueSeriesLoading,
                    onItemClick = viewModel::selectSearchResult,
                )

                // ── Popular (filter-aware) ──────────────────────────
                Text(
                    landing.popularTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                uiState.popularError?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.popularLoading && landing.popular.isEmpty()) {
                    CoverShimmerRow(cardWidth = 128.dp)
                } else if (landing.popular.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        items(landing.popular) { item ->
                            Box(Modifier.width(128.dp)) {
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
                }
                Spacer(modifier = Modifier.height(16.dp))

                // ── Highly Rated ────────────────────────────────────
                Text(
                    landing.highlyRatedTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
                uiState.highlyRatedError?.let { message ->
                    Text(
                        message,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.highlyRatedLoading && landing.highlyRated.isEmpty()) {
                    CoverShimmerRow(cardWidth = 128.dp)
                } else if (landing.highlyRated.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        items(landing.highlyRated) { item ->
                            Box(Modifier.width(128.dp)) {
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
                }
                Spacer(modifier = Modifier.height(16.dp))

                // ── New Arrivals (filter-aware) ─────────────────────
                Text(
                    "New Arrivals",
                    style = MaterialTheme.typography.titleMedium,
                    color = OnSurface,
                    fontWeight = FontWeight.Bold,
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
                Spacer(modifier = Modifier.height(8.dp))
                if (uiState.newReleasesLoading && landing.newReleases.isEmpty()) {
                    CoverShimmerRow(cardWidth = 128.dp)
                } else if (landing.newReleases.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 20.dp),
                    ) {
                        items(landing.newReleases) { item ->
                            Box(Modifier.width(128.dp)) {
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
                }

                Spacer(modifier = Modifier.height(24.dp))
                }
                }
                }
            }
        }
    }
}

@Composable
private fun DiscoverCarouselSection(
    title: String?,
    items: List<com.forgeandfable.data.local.entity.LibraryItemEntity>,
    isLoading: Boolean,
    onItemClick: (com.forgeandfable.data.local.entity.LibraryItemEntity) -> Unit,
) {
    if (title.isNullOrBlank()) return
    if (!isLoading && items.isEmpty()) return

    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = OnSurface,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    Spacer(modifier = Modifier.height(8.dp))
    if (isLoading && items.isEmpty()) {
        CoverShimmerRow(cardWidth = 128.dp)
    } else {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = 20.dp),
        ) {
            items(items) { item ->
                Box(Modifier.width(128.dp)) {
                    SearchResultCard(
                        title = item.title,
                        author = item.author,
                        coverUrl = item.coverUrl,
                        badge = item.source.name,
                        onClick = { onItemClick(item) },
                    )
                }
            }
        }
    }
    Spacer(modifier = Modifier.height(16.dp))
}

@Composable
private fun CoverShimmerRow(
    cardWidth: androidx.compose.ui.unit.Dp,
    count: Int = 5,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(horizontal = 20.dp),
    ) {
        items(count) {
            ForgeShimmerPlaceholder(
                modifier = Modifier
                    .width(cardWidth)
                    .aspectRatio(2f / 3f),
            )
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

// ─── Explore Genres (chips) ─────────────────────────────────────

@Composable
private fun ExploreGenresSection(
    genres: List<GenreItem>,
    isLoading: Boolean,
    error: String?,
    selectedGenre: GenreItem?,
    onGenreClick: (GenreItem) -> Unit,
    onClear: () -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = "Explore Genres",
            style = MaterialTheme.typography.titleMedium,
            color = OnSurface,
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.height(8.dp))

        error?.let { message ->
            FeedbackMessage(
                message = message,
                isError = false,
                modifier = Modifier.padding(bottom = 12.dp),
            )
        }

        if (isLoading && genres.isEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(6) {
                    ForgeShimmerPlaceholder(
                        modifier = Modifier
                            .width(72.dp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(999.dp)),
                    )
                }
            }
            return@Column
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(genres, key = { it.subject }) { genre ->
                val active = selectedGenre?.subject == genre.subject
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) Primary else SurfaceContainerLow)
                        .clickable {
                            if (active) onClear() else onGenreClick(genre)
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = genre.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (active) SurfaceDim else OnSurfaceVariant,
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
            GenreResultsShimmerGrid()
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
            Spacer(modifier = Modifier.height(16.dp))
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

@Composable
private fun GenreResultsShimmerGrid() {
    listOf(0, 1).forEach { _ ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            repeat(2) {
                ForgeShimmerPlaceholder(
                    modifier = Modifier
                        .weight(1f)
                        .aspectRatio(2f / 3f),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
    }
}
