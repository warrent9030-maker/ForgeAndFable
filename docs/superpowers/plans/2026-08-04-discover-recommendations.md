# Discover Recommendations Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans. Steps use checkbox (`- [ ]`) syntax.

**Goal:** Fix Popular/New feed quality and add Recommended, More like this, and Highly Rated rows on Discover.

**Architecture:** Clean Audible catalog sorts; taste-profile helpers from library metadata; ViewModel loads personalization + highly-rated feeds per media filter; DiscoverScreen renders new rows above Popular.

**Tech Stack:** Kotlin, Compose, JUnit4, Audible catalog (`BestSellers`, `-ReleaseDate`, `AvgRating`), Open Library `search.json` sorts.

## Global Constraints

- JDK 17 for Gradle.
- TDD for pure helpers and API keyword behavior.
- No multi-user collaborative filtering.
- Stay on branch `cursor/discover-filter-aware-landing-5589`.

---

### Task 1: Clean Audible catalog keywords + genre/rated feeds

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/remote/AudibleApi.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/repository/AudibleRepository.kt`
- Create: `app/src/main/java/com/forgeandfable/data/remote/AudibleCatalogRequest.kt` (URL builder for testability)
- Test: `app/src/test/java/com/forgeandfable/data/remote/AudibleCatalogRequestTest.kt`

- [ ] **Step 1: Failing test** — assert global BestSellers URL has no `keywords=`; genre Popular includes `keywords=fantasy`; Highly Rated uses `AvgRating`.

- [ ] **Step 2: Implement** `buildAudibleCatalogUrl(sortBy, limit, region, keywords?)`; wire `fetchTrending`/`fetchNewReleases` to omit keywords; add optional genre keywords; add `fetchHighlyRated`.

- [ ] **Step 3: Tests pass + commit**

---

### Task 2: Open Library highly rated + genre trending helpers

**Files:**
- Modify: `OpenLibraryApi.kt`, `OpenLibraryRepository.kt`
- Test: `OpenLibraryRepositoryTest.kt`

- [ ] **Step 1: Failing test** for `mapOpenLibrarySearchResultsToLibraryItems` already exists; add test that `fetchHighlyRated` uses sort rating via a small internal constant or documented query builder if extracted.

- [ ] **Step 2: Add** `fetchHighlyRated(limit)` with `sort=rating`, and `fetchTrending(limit, subject?)` / `fetchNew(limit, subject?)` that when subject set use subject browse or `q=subject:X`.

- [ ] **Step 3: Commit**

---

### Task 3: Taste profile + recommendation row resolver (pure)

**Files:**
- Create: `DiscoverTasteProfile.kt`, `DiscoverRecommendationRows.kt`
- Test: `DiscoverTasteProfileTest.kt`, `DiscoverRecommendationRowsTest.kt`

- [ ] Extract top genres/authors/series from library + recently viewed.
- [ ] Resolve which rows to show and titles (`Because you like X`, `More from Y`, `Continue SERIES`).
- [ ] Commit

---

### Task 4: ViewModel + Screen wiring

**Files:**
- Modify: `DiscoverViewModel.kt`, `DiscoverScreen.kt`, `DiscoverLandingContent.kt`
- Test: extend `DiscoverLandingContentTest.kt`

- [ ] Load recommended / more-like-this / highly-rated caches per media type from library taste + repos.
- [ ] Render rows on landing; hide personalization when empty.
- [ ] Refresh reloads them.
- [ ] Commit, push, update PR

---

## Spec coverage
| Spec | Task |
| Fix keywords | 1 |
| Genre-aware popular/new APIs | 1–2 |
| Recommended | 3–4 |
| More like this | 3–4 |
| Highly Rated | 1–2, 4 |
