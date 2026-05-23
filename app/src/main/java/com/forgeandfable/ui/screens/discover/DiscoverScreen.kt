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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.forgeandfable.ui.screens.search.SearchResultCard
import com.forgeandfable.ui.components.BottomNavDestination
import com.forgeandfable.ui.components.ForgeBottomNavBar
import com.forgeandfable.ui.components.ForgeCoverImage
import com.forgeandfable.ui.components.ForgeTopAppBar
import com.forgeandfable.ui.components.MiniPlayer
import com.forgeandfable.ui.theme.Background
import com.forgeandfable.ui.theme.Error
import com.forgeandfable.ui.theme.OnSurface
import com.forgeandfable.ui.theme.OnSurfaceVariant
import com.forgeandfable.ui.theme.OutlineVariant
import com.forgeandfable.ui.theme.Primary
import com.forgeandfable.ui.theme.PrimaryContainer
import com.forgeandfable.ui.theme.SurfaceContainer
import com.forgeandfable.ui.theme.SurfaceContainerHigh
import com.forgeandfable.ui.theme.SurfaceContainerHighest
import com.forgeandfable.ui.theme.SurfaceContainerLow
import com.forgeandfable.ui.theme.SurfaceDim
import com.forgeandfable.ui.theme.SurfaceVariant
import com.forgeandfable.ui.theme.Tertiary
import com.forgeandfable.data.remote.model.TorBoxTorrent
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
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel,
    onNavigateToLibrary: () -> Unit,
    onNavigateToSources: () -> Unit,
    onNavigateToStats: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToBookDetail: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsState()
    val scrollState = rememberScrollState()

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
                .fillMaxSize()
                .padding(bottom = 80.dp),
        ) {
            ForgeTopAppBar(
                title = "Forge & Fable",
                onSettingsClick = onNavigateToSettings,
                onSearchClick = onNavigateToSearch,
            )

            // Scrollable content
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState),
            ) {
                // ── Search bar (press Enter to search) ───────────────
                val focusManager = LocalFocusManager.current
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

                // ── Search results ───────────────────────────────
                if (uiState.searchError != null) {
                    FeedbackMessage(
                        message = uiState.searchError!!,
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
                }

                Spacer(Modifier.height(8.dp))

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
                        items(uiState.recentlyViewed) { item ->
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
                        items(uiState.topAudiobooks) { item ->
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
                        items(uiState.newReleases) { item ->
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

                // ── From Your TorBox ────────────────────────────
                if (uiState.torBoxLoading) {
                    Text(
                        "Loading TorBox content…",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                } else if (uiState.torBoxError != null) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "From Your TorBox",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    FeedbackMessage(
                        message = uiState.torBoxError!!,
                        isError = true,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                } else if (uiState.torBoxItems.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "From Your TorBox",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OnSurface,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    uiState.torBoxItems.forEach { torrent ->
                        TorBoxBrowseRow(
                            torrent = torrent,
                            added = uiState.addedItemId == "${torrent.id}",
                            onAdd = { viewModel.addTorrentToLibrary(torrent) },
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }

                Spacer(Modifier.height(32.dp))
            }
        }

        // 6. MiniPlayer overlay
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
            MiniPlayer(
                title = "The Obsidian Spire",
                subtitle = "Chapter 4: The Ascent",
                progressFraction = 0.35f,
                trailingSubtitle = "5:18:09 left in book",
                isPlaying = true,
                onPlayPauseClick = { },
                onReplay10Click = { },
                onForward10Click = { },
            )
        }

        // 7. BottomNav
        ForgeBottomNavBar(
            selected = BottomNavDestination.DISCOVER,
            onSelect = { dest ->
                when (dest) {
                    BottomNavDestination.LIBRARY -> onNavigateToLibrary()
                    BottomNavDestination.SOURCES -> onNavigateToSources()
                    BottomNavDestination.STATS -> onNavigateToStats()
                    else -> { }
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter),
        )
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
                        SearchMediaFilter.ALL -> "All"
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
            items(featuredBooks) { book ->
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

// ─── Explore Genres (2×2 grid) ──────────────────────────────────

private data class Genre(val icon: String, val label: String, val color: Color)

private val genres = listOf(
    Genre("⚔️", "Epic Fantasy", Primary),
    Genre("📜", "Historical", Primary),
    Genre("💀", "Grimdark", Primary),
    Genre("🎧", "Audiobooks", Primary),
)

@Composable
private fun ExploreGenresSection() {
    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = "Explore Genres",
            style = MaterialTheme.typography.headlineSmall,
            color = OnSurface,
        )
        Spacer(Modifier.height(12.dp))

        // 2×2 grid manually
        genres.chunked(2).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                row.forEach { genre ->
                    GenreCard(genre = genre, modifier = Modifier.weight(1f))
                }
                // fill remaining if odd count
                if (row.size < 2) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun GenreCard(genre: Genre, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceContainer)
            .clickable { /* filter by genre */ }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(SurfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Text(genre.icon, fontSize = 20.sp)
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = genre.label,
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
        )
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

        Text(
            text = arrival.title,
            style = MaterialTheme.typography.labelLarge,
            color = OnSurface,
            maxLines = 1,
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

@Composable
private fun TorBoxBrowseRow(
    torrent: TorBoxTorrent,
    added: Boolean,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(SurfaceContainerLow)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                torrent.name,
                style = MaterialTheme.typography.labelLarge,
                color = OnSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (torrent.size != null) {
                Text(
                    formatSize(torrent.size),
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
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
                if (added) "✓ Added" else "+ Add",
                style = MaterialTheme.typography.labelMedium,
                color = if (added) SurfaceDim else OnSurface,
            )
        }
    }
}

private fun formatSize(bytes: Long?): String {
    if (bytes == null) return ""
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var size = bytes.toDouble()
    var unitIndex = 0
    while (size >= 1024 && unitIndex < units.size - 1) {
        size /= 1024
        unitIndex++
    }
    return "%.1f %s".format(size, units[unitIndex])
}
