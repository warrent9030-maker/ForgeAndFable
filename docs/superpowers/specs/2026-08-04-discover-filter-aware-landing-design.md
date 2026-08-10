# Discover filter-aware landing

## Goal
Make the Discover landing content follow the Audiobooks / Ebooks pill, and polish the page with genre chips, skeleton loaders, and dead-code cleanup.

## Scope
1. **Filter-aware landing rows (Option A):** Popular and New Arrivals switch between Audible (audiobooks) and Open Library (ebooks) when the media pill changes. Row titles and search placeholder update to match.
2. **Genre chips:** Replace the Explore Genres dropdown with a horizontally scrolling chip row. Selecting a chip browses that genre; tapping the selected chip (or a Clear control) clears selection.
3. **Skeleton loaders:** Use existing `ForgeShimmerPlaceholder` for popular / new-arrival / genre-result loading instead of plain "Loading…" text.
4. **Dead-code cleanup:** Remove unused `FeaturedSection`, `TrendingNowSection`, `NewArrivalsSection` (static sample data) and fix the stale file header comment.

## Non-goals
- Adding an "All" pill
- Persisting the selected pill across launches
- Persisting Recently Viewed
- Per-source search loading indicators
- New media types (podcasts / stories)

## Architecture

### Data
- Extend `OpenLibraryApi` / `OpenLibraryRepository` with:
  - `fetchTrending(limit)` via `search.json?q=language:eng&sort=trending&limit=N`
  - `fetchNew(limit)` via `search.json?q=language:eng&sort=new&limit=N`
- Reuse existing search-result → `LibraryItemEntity` mapping.
- Keep Audible `fetchTrending` / `fetchNewReleases` for audiobooks.
- Prefer search-sort feeds over `/trending/{period}.json` (historically flaky). Fall back to curated sample ebook titles when feeds fail or return empty (same pattern as audiobooks today).

### ViewModel
- Keep `searchMediaFilter` as the single source of truth for landing content.
- Cache both media feeds in state so pill switching does not refetch:
  - `audiobookPopular` / `ebookPopular`
  - `audiobookNewReleases` / `ebookNewReleases`
- Displayed rows = the cache for the active filter.
- On init: load audiobook feeds (current path), then preload ebook feeds in the background.
- On filter change: already re-runs search / genre browse; landing rows just swap to the other cache (load on demand if still empty).

### UI
- Landing section titles: "Popular Audiobooks" / "Popular Ebooks", "New Arrivals" (context from the "Showing X only" caption + filter).
- Search placeholder: "Search audiobooks…" / "Search ebooks…".
- Genre chips: `LazyRow` of rounded chips using `GenreItem.label` (icon optional, keep subtle).
- Skeletons: horizontal row of 4–5 cover-shaped shimmer boxes while popular/new are loading; genre grid shows 2×2 shimmer tiles when loading with empty results.

## Error handling
- Feed failure → fallback samples + non-blocking caption (existing audiobook pattern).
- Empty successful feed → same fallback.
- Genre browse / search behavior unchanged.

## Testing
- Unit-test Open Library trending/new mapping (pure mappers / result shaping) without live HTTP.
- Unit-test Discover landing selection helpers (which list is shown for a given filter + cache state).
- Existing Discover search/ranker/dedupe tests remain green.

## Success criteria
- Selecting Ebooks shows ebook popular/new rows (not Audible).
- Selecting Audiobooks restores audiobook rows.
- Genres are one-tap chips.
- Loading states use shimmer placeholders.
- No unused Featured/Trending/static New Arrivals code remains in `DiscoverScreen.kt`.
