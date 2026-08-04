# Discover Filter-Aware Landing Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make Discover landing rows follow the Audiobooks/Ebooks pill, replace the genre dropdown with chips, add shimmer loaders, and remove dead Discover UI.

**Architecture:** Open Library search-sort feeds power ebook popular/new caches in `DiscoverViewModel`; the active `searchMediaFilter` selects which cache the UI shows. Genre chips and `ForgeShimmerPlaceholder` are Compose-only changes on `DiscoverScreen`.

**Tech Stack:** Kotlin, Jetpack Compose, Hilt, JUnit4, Open Library `search.json`, Audible catalog APIs.

## Global Constraints

- JDK 17 for Gradle (`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64`).
- Follow TDD for mapper/helper logic; UI Compose changes verified by compile + existing unit tests.
- Do not add podcasts/stories, "All" pill, or pill persistence.
- Prefer `search.json?sort=trending|new` over `/trending/{period}.json`.

---

### Task 1: Open Library trending/new search helpers

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/remote/OpenLibraryApi.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/repository/OpenLibraryRepository.kt`
- Test: `app/src/test/java/com/forgeandfable/data/repository/OpenLibraryRepositoryTest.kt`

**Interfaces:**
- Consumes: existing `OpenLibrarySearchResponse` / `OpenLibraryDoc` / `OpenLibrarySearchResult` mapping in `OpenLibraryApi.search`
- Produces:
  - `OpenLibraryApi.search(query, author, sort, limit): Result<List<OpenLibrarySearchResult>>`
  - `OpenLibraryRepository.fetchTrending(limit: Int): Result<List<LibraryItemEntity>>`
  - `OpenLibraryRepository.fetchNew(limit: Int): Result<List<LibraryItemEntity>>`
  - `mapOpenLibrarySearchResultsToLibraryItems(results: List<OpenLibrarySearchResult>): List<LibraryItemEntity>` (internal, for tests)

- [ ] **Step 1: Write the failing test**

Add to `OpenLibraryRepositoryTest.kt`:

```kotlin
@Test
fun searchResultsMapToEbookLibraryItems() {
    val results = listOf(
        OpenLibrarySearchResult(
            title = "Trending Novel",
            author = "A. Author",
            coverUrl = "https://covers.openlibrary.org/b/id/1-L.jpg",
            workKey = "/works/OL1W",
            editionKey = "OL1M",
            editionCount = 10,
            ebookCount = 2,
            languages = listOf("eng"),
        ),
    )

    val items = mapOpenLibrarySearchResultsToLibraryItems(results)

    assertEquals(1, items.size)
    assertEquals("Trending Novel", items[0].title)
    assertEquals("A. Author", items[0].author)
    assertEquals(MediaType.EBOOK, items[0].mediaType)
    assertEquals(ContentSource.OPEN_LIBRARY, items[0].source)
    assertEquals("OL1M", items[0].sourceId)
}
```

- [ ] **Step 2: Run test to verify it fails**

Run:
`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests com.forgeandfable.data.repository.OpenLibraryRepositoryTest.searchResultsMapToEbookLibraryItems`

Expected: FAIL — `mapOpenLibrarySearchResultsToLibraryItems` unresolved.

- [ ] **Step 3: Extract mapper + add API/repository methods**

1. Extract the existing `OpenLibraryApi.search` doc→`OpenLibrarySearchResult` body so `search` accepts optional `sort: String? = null` and `limit: Int? = null` query params (`sort` and `limit` only added when non-null).
2. In `OpenLibraryRepository`, extract entity mapping used by `search()` into:

```kotlin
internal fun mapOpenLibrarySearchResultsToLibraryItems(
    results: List<OpenLibrarySearchResult>,
): List<LibraryItemEntity> = results.map { result ->
    LibraryItemEntity(
        title = result.title,
        author = result.author ?: "Unknown Author",
        description = result.description.orEmpty(),
        genres = result.subjects.joinToGenreString(), // reuse private helper; make internal if needed
        coverUrl = result.coverUrl,
        mediaType = MediaType.EBOOK,
        format = MediaFormat.EPUB,
        source = ContentSource.OPEN_LIBRARY,
        sourceId = result.openLibrarySourceId(),
        remoteUrl = result.coverUrl,
    )
}
```

3. Add:

```kotlin
suspend fun fetchTrending(limit: Int = 20): Result<List<LibraryItemEntity>> = runCatching {
    val results = openLibraryApi.search(
        query = "language:eng",
        sort = "trending",
        limit = limit,
    ).getOrThrow()
    mapOpenLibrarySearchResultsToLibraryItems(results)
}

suspend fun fetchNew(limit: Int = 12): Result<List<LibraryItemEntity>> = runCatching {
    val results = openLibraryApi.search(
        query = "language:eng",
        sort = "new",
        limit = limit,
    ).getOrThrow()
    mapOpenLibrarySearchResultsToLibraryItems(results)
}
```

4. Refactor existing `search()` to call the new mapper (descriptions path can still enrich before mapping).

- [ ] **Step 4: Run test to verify it passes**

Same command as Step 2. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/forgeandfable/data/remote/OpenLibraryApi.kt \
  app/src/main/java/com/forgeandfable/data/repository/OpenLibraryRepository.kt \
  app/src/test/java/com/forgeandfable/data/repository/OpenLibraryRepositoryTest.kt
git commit -m "feat(openlibrary): add trending and new ebook feeds"
```

---

### Task 2: Filter-aware Discover landing selection

**Files:**
- Create: `app/src/main/java/com/forgeandfable/ui/screens/discover/DiscoverLandingContent.kt`
- Create: `app/src/test/java/com/forgeandfable/ui/screens/discover/DiscoverLandingContentTest.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/discover/DiscoverViewModel.kt`

**Interfaces:**
- Consumes: `SearchMediaFilter`, `LibraryItemEntity`, Audible + Open Library feed methods
- Produces:
  - `data class DiscoverLandingRows(val popular: List<LibraryItemEntity>, val newReleases: List<LibraryItemEntity>, val popularTitle: String, val searchPlaceholder: String)`
  - `fun resolveDiscoverLandingRows(filter, audiobookPopular, ebookPopular, audiobookNew, ebookNew): DiscoverLandingRows`
  - ViewModel state fields for both caches + loading/error per media type (or shared loading keyed by active filter)

- [ ] **Step 1: Write the failing test**

```kotlin
class DiscoverLandingContentTest {
    @Test
    fun resolvesAudiobookRowsWhenFilterIsAudiobooks() {
        val audioPopular = listOf(item("Audio Hit", MediaType.AUDIOBOOK))
        val ebookPopular = listOf(item("Ebook Hit", MediaType.EBOOK))
        val audioNew = listOf(item("Audio New", MediaType.AUDIOBOOK))
        val ebookNew = listOf(item("Ebook New", MediaType.EBOOK))

        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.AUDIOBOOKS,
            audiobookPopular = audioPopular,
            ebookPopular = ebookPopular,
            audiobookNewReleases = audioNew,
            ebookNewReleases = ebookNew,
        )

        assertEquals(audioPopular, rows.popular)
        assertEquals(audioNew, rows.newReleases)
        assertEquals("Popular Audiobooks", rows.popularTitle)
        assertEquals("Search audiobooks…", rows.searchPlaceholder)
    }

    @Test
    fun resolvesEbookRowsWhenFilterIsEbooks() {
        val audioPopular = listOf(item("Audio Hit", MediaType.AUDIOBOOK))
        val ebookPopular = listOf(item("Ebook Hit", MediaType.EBOOK))
        val audioNew = listOf(item("Audio New", MediaType.AUDIOBOOK))
        val ebookNew = listOf(item("Ebook New", MediaType.EBOOK))

        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.EBOOKS,
            audiobookPopular = audioPopular,
            ebookPopular = ebookPopular,
            audiobookNewReleases = audioNew,
            ebookNewReleases = ebookNew,
        )

        assertEquals(ebookPopular, rows.popular)
        assertEquals(ebookNew, rows.newReleases)
        assertEquals("Popular Ebooks", rows.popularTitle)
        assertEquals("Search ebooks…", rows.searchPlaceholder)
    }
}
```

Helper `item(title, mediaType)` builds a minimal `LibraryItemEntity`.

- [ ] **Step 2: Run test to verify it fails**

Run:
`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests com.forgeandfable.ui.screens.discover.DiscoverLandingContentTest`

Expected: FAIL — unresolved `resolveDiscoverLandingRows`.

- [ ] **Step 3: Implement helper + wire ViewModel**

Create `DiscoverLandingContent.kt` with the data class + `resolveDiscoverLandingRows`.

Update `DiscoverUiState`:
- Rename conceptually via new fields (keep names clear):
  - `audiobookPopular`, `ebookPopular`, `audiobookNewReleases`, `ebookNewReleases`
  - `audiobookPopularLoading` / `ebookPopularLoading` (or one `popularLoading` reflecting active filter)
  - Same for new releases + errors
- Simplest workable shape:

```kotlin
val audiobookPopular: List<LibraryItemEntity> = emptyList(),
val ebookPopular: List<LibraryItemEntity> = emptyList(),
val popularLoading: Boolean = false,
val popularError: String? = null,
val audiobookNewReleases: List<LibraryItemEntity> = emptyList(),
val ebookNewReleases: List<LibraryItemEntity> = emptyList(),
val newReleasesLoading: Boolean = false,
val newReleasesError: String? = null,
```

`init`: `loadGenres()`; `loadAudiobookFeeds()` then `loadEbookFeeds()`.

`onSearchMediaFilterChanged`: update filter; re-search / re-browse as today; if the target cache is empty and not loading, trigger the matching load.

`refresh`: reload genres + both feed pairs + active search/genre.

Fallback ebook samples: 4 classic/popular titles with Open Library–style entities (title/author only is fine; cover URLs optional).

- [ ] **Step 4: Run tests**

Run DiscoverLandingContentTest + OpenLibraryRepositoryTest. Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/forgeandfable/ui/screens/discover/DiscoverLandingContent.kt \
  app/src/test/java/com/forgeandfable/ui/screens/discover/DiscoverLandingContentTest.kt \
  app/src/main/java/com/forgeandfable/ui/screens/discover/DiscoverViewModel.kt
git commit -m "feat(discover): cache filter-aware popular and new rows"
```

---

### Task 3: DiscoverScreen UI — chips, skeletons, filter-aware rows, cleanup

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/discover/DiscoverScreen.kt`
- Uses: `com.forgeandfable.ui.components.ForgeShimmerPlaceholder`

**Interfaces:**
- Consumes: `resolveDiscoverLandingRows(...)` (or inline from uiState caches + filter), `GenreItem`, existing ViewModel callbacks

- [ ] **Step 1: Update header comment + remove dead composables**

Delete from `DiscoverScreen.kt`:
- `FeaturedSection`, `FeaturedBook`, `featuredBooks`, `FeaturedCard`
- `TrendingNowSection`, `TrendingItem`, `trendingItems`, `TrendingRow`
- `NewArrivalsSection`, `NewArrival`, `newArrivals`, `NewArrivalCard`

Replace the file KDoc with the live sections list (search, pills, genres chips, recently viewed, popular, new arrivals).

- [ ] **Step 2: Wire filter-aware landing + placeholder**

At composition time:

```kotlin
val landing = resolveDiscoverLandingRows(
    filter = uiState.searchMediaFilter,
    audiobookPopular = uiState.audiobookPopular,
    ebookPopular = uiState.ebookPopular,
    audiobookNewReleases = uiState.audiobookNewReleases,
    ebookNewReleases = uiState.ebookNewReleases,
)
```

Use `landing.searchPlaceholder` in the search field. Use `landing.popularTitle` for the popular row header. Render `landing.popular` / `landing.newReleases` instead of `topAudiobooks` / `newReleases`.

- [ ] **Step 3: Replace genre dropdown with chips**

Replace `ExploreGenresSection`'s `ExposedDropdownMenuBox` with:

```kotlin
LazyRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    contentPadding = PaddingValues(horizontal = 0.dp),
) {
    items(genres) { genre ->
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
```

Keep "Explore Genres" title + error / loading text above the chips. Remove unused dropdown imports if unused.

- [ ] **Step 4: Add shimmer loading rows**

While `popularLoading && landing.popular.isEmpty()`, show a `LazyRow` of 5 `ForgeShimmerPlaceholder(Modifier.width(128.dp).aspectRatio(2f/3f))` instead of "Loading popular…" text. Same for new releases. For genre results loading with empty list, show a 2-column grid of 4 shimmer cover placeholders.

- [ ] **Step 5: Compile / unit-test smoke**

Run:
`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:compileDebugKotlin :app:testDebugUnitTest --tests com.forgeandfable.ui.screens.discover.* --tests com.forgeandfable.data.repository.OpenLibraryRepositoryTest`

Expected: BUILD SUCCESSFUL, all tests PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/forgeandfable/ui/screens/discover/DiscoverScreen.kt
git commit -m "feat(discover): genre chips, shimmer loaders, filter-aware UI"
```

---

## Spec coverage self-check

| Spec requirement | Task |
|---|---|
| Filter-aware popular/new | Task 2 + Task 3 |
| Open Library ebook feeds | Task 1 |
| Genre chips | Task 3 |
| Shimmer loaders | Task 3 |
| Dead-code cleanup | Task 3 |
| Fallback samples on feed failure | Task 2 |
| Dual-cache for instant pill switch | Task 2 |
| Unit tests for mapping + landing resolution | Tasks 1–2 |
