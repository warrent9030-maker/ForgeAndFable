package com.forgeandfable.ui.screens.discover

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.GenreItem
import com.forgeandfable.ui.screens.search.SearchResultCard
import com.forgeandfable.ui.components.ForgeEmptyState
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeCircleIconButton
import com.forgeandfable.ui.components.ForgeSectionHeader
import com.forgeandfable.ui.components.ForgeShimmerPlaceholder
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceContainerLowest
import com.forgeandfable.ui.theme.WhiteOverlay5
import com.forgeandfable.ui.theme.WhiteOverlay10
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.Tertiary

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
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
        audiobookCatalogueOffline = uiState.audiobookCatalogueOffline,
        ebookCatalogueOffline = uiState.ebookCatalogueOffline,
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
            DiscoverHeader(onSettingsClick = onNavigateToSettings)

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
                    shape = RoundedCornerShape(16.dp),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = OnSurface),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = null,
                            tint = OnSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    },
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
                        focusedContainerColor = SurfaceContainerLow,
                        unfocusedContainerColor = SurfaceContainerLow,
                        focusedBorderColor = Primary.copy(alpha = 0.45f),
                        unfocusedBorderColor = WhiteOverlay5,
                        cursorColor = Primary,
                    ),
                )

                SearchMediaFilterRow(
                    selected = uiState.searchMediaFilter,
                    onSelect = viewModel::onSearchMediaFilterChanged,
                )
                // The "Showing Audiobooks only" line that used to sit here was
                // added (Batch 2) to make the scope explicit when the filter was
                // two loose chips. The segmented control above now states the
                // same thing as the control itself, so the line was repeating
                // it a row later.
                Spacer(modifier = Modifier.height(4.dp))
                // A failed search shows its own Retry; one banner is enough.
                if (landing.catalogueOffline && uiState.searchError == null) {
                    FeedbackMessage(
                        message = "Can't reach the catalogue. You're seeing offline suggestions.",
                        isError = true,
                        actionLabel = "Retry",
                        onAction = viewModel::refresh,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }
                }

                item {
                // ── Search results ───────────────────────────────
                if (uiState.searchError != null) {
                    val failed = uiState.searchResults.isEmpty()
                    FeedbackMessage(
                        message = uiState.searchError.orEmpty(),
                        isError = failed,
                        actionLabel = "Retry".takeIf { failed },
                        onAction = viewModel::submitSearch,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )
                }

                val searchStatus = CatalogSearchProgress.statusLine(uiState.searchProviders)
                if (searchStatus != null) {
                    Text(
                        searchStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }

                if (uiState.searchResults.isNotEmpty()) {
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
                    uiState.searchError == null &&
                    !uiState.searchLoading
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
                    ForgeSectionHeader(
                        title = "Recently viewed",
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = DiscoverRailContentPadding,
                    ) {
                        items(uiState.recentlyViewed, key = { it.discoverListKey() }) { item ->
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

                // The recommendation cluster leads as an editorial card rather
                // than a fourth identical rail — same DiscoverTasteProfile
                // data, same click target, stacked covers instead of a row.
                DiscoverFeatureCard(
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
                ForgeSectionHeader(
                    title = landing.popularTitle,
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
                        contentPadding = DiscoverRailContentPadding,
                    ) {
                        items(landing.popular, key = { it.discoverListKey() }) { item ->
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
                ForgeSectionHeader(
                    title = landing.highlyRatedTitle,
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
                        contentPadding = DiscoverRailContentPadding,
                    ) {
                        items(landing.highlyRated, key = { it.discoverListKey() }) { item ->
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
                ForgeSectionHeader(
                    title = "New Arrivals",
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
                        contentPadding = DiscoverRailContentPadding,
                    ) {
                        items(landing.newReleases, key = { it.discoverListKey() }) { item ->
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

/** Covers shown in the feature card before the rest collapse into a +N tile. */
private const val FEATURE_CARD_COVERS = 3

/**
 * Horizontal inset plus a little vertical slack so LazyRow's clip-to-bounds
 * cannot shave the author line that sits under each cover.
 */
private val DiscoverRailContentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp)

@Composable
private fun DiscoverFeatureCard(
    title: String?,
    items: List<com.forgeandfable.data.local.entity.LibraryItemEntity>,
    isLoading: Boolean,
    onItemClick: (com.forgeandfable.data.local.entity.LibraryItemEntity) -> Unit,
) {
    if (title.isNullOrBlank()) return
    if (!isLoading && items.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Primary.copy(alpha = 0.13f),
                        SurfaceContainerLow,
                        SurfaceContainerLowest,
                    ),
                ),
            )
            .border(1.dp, Primary.copy(alpha = 0.18f), RoundedCornerShape(22.dp))
            .padding(20.dp),
    ) {
        Text(
            text = "RECOMMENDED FOR YOU",
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
            color = Primary,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            // The personalisation title is already a sentence — "Because you
            // like Nonfiction" — so it carries the headline rather than an
            // invented cluster name.
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 19.sp, lineHeight = 26.sp),
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(14.dp))
        if (isLoading && items.isEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(FEATURE_CARD_COVERS) {
                    ForgeShimmerPlaceholder(
                        modifier = Modifier
                            .width(46.dp)
                            .height(66.dp),
                    )
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items.take(FEATURE_CARD_COVERS).forEach { item ->
                    ForgeCoverImage(
                        url = item.coverUrl,
                        fallbackLabel = item.title,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier
                            .width(46.dp)
                            .height(66.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceContainer)
                            .clickable(
                                onClickLabel = item.title,
                                role = Role.Button,
                            ) { onItemClick(item) },
                    )
                }
                val remaining = items.size - FEATURE_CARD_COVERS
                if (remaining > 0) {
                    // Opens the first of the remaining items; the rail below
                    // still lists them all.
                    Box(
                        modifier = Modifier
                            .width(46.dp)
                            .height(66.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(WhiteOverlay5)
                            .border(1.dp, WhiteOverlay10, RoundedCornerShape(8.dp))
                            .clickable(
                                onClickLabel = "$remaining more recommendations",
                                role = Role.Button,
                            ) { items.getOrNull(FEATURE_CARD_COVERS)?.let(onItemClick) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "+$remaining",
                            style = MaterialTheme.typography.labelMedium,
                            color = Primary,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(20.dp))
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

    ForgeSectionHeader(
        title = title,
        modifier = Modifier.padding(horizontal = 20.dp),
    )
    if (isLoading && items.isEmpty()) {
        CoverShimmerRow(cardWidth = 128.dp)
    } else {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = DiscoverRailContentPadding,
        ) {
            items(items, key = { it.discoverListKey() }) { item ->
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
        contentPadding = DiscoverRailContentPadding,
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
private fun DiscoverHeader(onSettingsClick: () -> Unit) {
    val density = LocalDensity.current
    val compactStatusBarPadding = with(density) {
        (WindowInsets.statusBars.getTop(this).toDp() - 12.dp).coerceAtLeast(0.dp)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, top = compactStatusBarPadding, end = 20.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Discover",
            style = MaterialTheme.typography.headlineMedium,
            color = OnSurface,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        ForgeCircleIconButton(
            icon = Icons.Filled.Settings,
            contentDescription = "Settings",
            onClick = onSettingsClick,
        )
    }
}

/**
 * The media-type filter as a segmented pill: two halves of one control, so the
 * choice reads as a either/or rather than as two independent chips.
 */
@Composable
private fun SearchMediaFilterRow(
    selected: SearchMediaFilter,
    onSelect: (SearchMediaFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(SurfaceContainerLow)
            .border(1.dp, WhiteOverlay5, RoundedCornerShape(999.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SearchMediaFilter.entries.forEach { filter ->
            val active = selected == filter
            val label = when (filter) {
                SearchMediaFilter.AUDIOBOOKS -> "Audiobooks"
                SearchMediaFilter.EBOOKS -> "Ebooks"
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) Primary.copy(alpha = 0.16f) else Color.Transparent)
                    .then(
                        if (active) {
                            Modifier.border(1.dp, Primary.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
                        } else {
                            Modifier
                        },
                    )
                    .selectable(
                        selected = active,
                        onClick = { onSelect(filter) },
                        role = Role.RadioButton,
                    ),
                horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = when (filter) {
                        SearchMediaFilter.AUDIOBOOKS -> Icons.Filled.Headphones
                        SearchMediaFilter.EBOOKS -> Icons.AutoMirrored.Filled.MenuBook
                    },
                    contentDescription = null,
                    tint = if (active) Primary else OnSurfaceVariant,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (active) Primary else OnSurfaceVariant,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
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
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isError) Error.copy(alpha = 0.14f) else SurfaceContainerLow)
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) Error else Primary,
            modifier = Modifier.weight(1f).padding(vertical = 6.dp),
        )
        if (actionLabel != null) {
            TextButton(onClick = onAction) { Text(actionLabel) }
        }
    }
}

// ─── Explore Genres (chips) ─────────────────────────────────────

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
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        ForgeSectionHeader(title = "Explore genres")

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

        // Wraps rather than scrolling sideways, so no genre sits off-screen
        // looking like clipping. All twelve at once is four rows of chips on a
        // phone, so the tail collapses behind a More toggle instead.
        var showAllGenres by rememberSaveable { mutableStateOf(false) }
        val visibleGenres = if (showAllGenres) genres else genres.take(COLLAPSED_GENRE_COUNT)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            visibleGenres.forEach { genre ->
                val active = selectedGenre?.subject == genre.subject
                DiscoverGenreChip(
                    label = genre.label,
                    selected = active,
                    onClick = { if (active) onClear() else onGenreClick(genre) },
                )
            }
        }
        if (genres.size > COLLAPSED_GENRE_COUNT) {
            Text(
                text = if (showAllGenres) {
                    "Fewer genres"
                } else {
                    "More genres (${genres.size - COLLAPSED_GENRE_COUNT})"
                },
                style = MaterialTheme.typography.labelMedium,
                color = Primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(role = Role.Button) { showAllGenres = !showAllGenres }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
            )
        }
    }
}

/** Genres shown before the rest collapse behind the More toggle. */
private const val COLLAPSED_GENRE_COUNT = 6

@Composable
private fun DiscoverGenreChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .height(44.dp)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(if (selected) Primary.copy(alpha = 0.14f) else SurfaceContainerHigh)
                .border(
                    1.dp,
                    if (selected) Primary.copy(alpha = 0.45f) else WhiteOverlay5,
                    RoundedCornerShape(17.dp),
                )
                .padding(horizontal = 13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) Primary else OnSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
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
