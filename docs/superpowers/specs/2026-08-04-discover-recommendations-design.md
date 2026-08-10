# Discover recommendations & feed quality

## Goal
Make Discover’s Popular / New Arrivals actually popularity- and recency-ranked, add genre-aware variants, and introduce three personalization rows: Recommended for you, More like this (author/series), and Highly Rated.

## Scope
1. **Fix Audible feed pollution** — drop `keywords="popular audiobooks"` / `"new releases audiobooks"` from global BestSellers / `-ReleaseDate` catalog calls so sorts are clean.
2. **Genre-aware Popular / New** — when a genre chip is selected, Popular/New use that genre’s BestSellers / newest feeds (Audible keywords=genre + BestSellers / `-ReleaseDate`; Open Library subject browse with trending/new sorts where possible). Landing rows remain the default when no genre is selected; genre browse results stay as the primary genre view, with optional genre-scoped popular/new titles in row headers when browsing isn’t showing a full grid—or more simply: when no genre selected, show global feeds; when genre selected we already replace landing with genre results. For this work, genre-aware means: **Recommended** and optional **Popular in {Genre}** derived from the user’s top library genre, plus fixing global feeds. Also expose repository APIs that accept an optional genre so ViewModel can load “Popular in Fantasy” when library top genre is Fantasy.
3. **Recommended for you (Option A)** — infer top genres from library (+ recently viewed), pull a filtered popular feed for that genre, title like `Because you like Fantasy`. Cold-start → hide row or fall back to Highly Rated.
4. **More like this (Option B)** — from frequent library authors / unfinished series, search same author and next-in-series candidates; exclude items already in library. Title like `More from Brandon Sanderson` or `Continue the series`.
5. **Highly Rated (Option C, practical)** — Audible `products_sort_by=AvgRating`; Open Library `sort=rating` (fallback `readinglog`). Cross-user collaborative filtering is out of scope (no multi-user signals); local rating sort + library-overlap boost on Recommended is the stand-in.

## Non-goals
- Server-side collaborative filtering / ML
- Persisting recommendation history
- Changing search ranking

## Architecture

### Data layer
- `AudibleApi.fetchCatalogResults(sortBy, limit, region, keywords = null)` — keywords optional; omit for clean global sorts.
- New: `AudibleRepository.fetchHighlyRated(limit)`, `fetchTrending(limit, genre?)`, `fetchNewReleases(limit, genre?)`.
- New: `OpenLibraryRepository.fetchHighlyRated(limit)` via `sort=rating` (fallback path in ViewModel if empty).
- Pure helpers (unit-tested):
  - `DiscoverTasteProfile.fromLibrary(items, recentlyViewed)` → top genres, top authors, series in progress
  - `DiscoverRecommendationCopy` → row titles
  - Dedupe against library sourceIds when assembling rows

### ViewModel / UI
New rows on Discover landing (no genre selected), filter-aware, dual-cached where useful:
1. Recommended for you (if taste profile has genres)
2. More like this (if authors/series available)
3. Popular (existing, fixed)
4. Highly Rated (new)
5. New Arrivals (existing, fixed)

When library empty: show Popular, Highly Rated, New Arrivals only.

### Error handling
Same pattern as today: fallback sample lists + non-blocking captions; never blank the whole page.

## Testing
- Unit tests for taste profile extraction, recommendation row resolution, Audible keywords-null behavior via catalog URL builder if extracted, Open Library highly-rated mapping.
- Existing Discover landing / Open Library tests stay green.

## Success criteria
- Global Audible popular/new requests do not send the old keyword pollution strings.
- Discover shows Recommended / More like this when library has signal.
- Highly Rated row loads for both media filters.
- Selecting Ebooks still swaps all personalization rows to ebook sources.
