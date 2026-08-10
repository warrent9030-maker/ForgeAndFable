# Historical Forge & Fable feature roadmap (superseded)

> Historical planning record only. The checklist below predates the current implementation and is not an outstanding requirements list. Implemented behaviour is documented in `PROJECT_MAP.md`; genuinely deferred work is in `TODO.md`. Do not use this file to infer current architecture or release status.

> Combined roadmap from the implementation plans and public-beta audit. The ordering below optimizes for user trust, basic usability, and beta readiness before deeper polish.

---

## Summary Table

### Phase 0 — Beta Blockers

| ID | Feature | Why It Matters | DB Migration | Est. Effort |
|---|---|---|---|---|
| B1 | Local File Import & First-Run Setup | Users need a useful first path without debrid or scrapers | None | 6-8h |
| B2a/B2b | EPUB + PDF Reader Foundations | Ebooks must actually render and resume | Yes (`progress.chapter_index`; existing PDF page field reused) | 12-18h |
| B3 | Foreground Download Service | Long downloads need progress, ETA, cancellation, notifications | None | 6-8h |
| B4 | Storage Management Dashboard | Prevent orphaned files and mystery storage growth | None | 4-6h |
| B5 | Backup & Restore | Prevent data/progress loss between installs/devices | None | 8-10h |
| B6 | Pull-to-Refresh + Empty/Error States | Replace raw failures and blank states with retryable UI | None | 5-7h |
| B7 | Source Trust, Ranking, and Friendly Errors | Scraper/debrid results must feel safe and understandable | None | 5-8h |

### Phase 1 — Beta Quality

| ID | Feature | Why It Matters | DB Migration | Est. Effort |
|---|---|---|---|---|
| Q1 | Custom Shelves / Collections | Gives users basic library organization beyond series | Yes (new collection tables) | 8-12h |
| Q2 | Genre & Subject Discovery | Turns static Discover UI into real browsing | Yes (`library_items.genres`) | 6-8h |
| Q3 | Scraper Pagination + SyncWorker Activation | Makes large sources and background refresh actually work | None | 6-9h |
| Q4 | Bookmarks, Highlights, and Notes | Core reader/listener retention feature | Yes (bookmark/note tables) | 8-12h |

### Phase 2 — Polish / Post-Beta

| ID | Feature | Why It Matters | DB Migration | Est. Effort |
|---|---|---|---|---|
| P1 | End-of-Chapter Sleep Timer | Audiobook polish; useful but not beta-blocking | None | 3-5h |
| P2 | Reading Goals | Engagement layer after core reader/download trust is solid | Yes (`user_settings` goal columns) | 4-6h |

> **Important**: Schema-changing features should not all compete for `10→11`. Either implement all chosen schema changes in one coordinated migration, or sequence them as `10→11→12→13...` in the order they land.

---

## B1. Local File Import & First-Run Setup

### Current State
The app can download files into app-private storage, but there is no user-facing way to import existing EPUB, PDF, M4B, MP3, M4A, AAC, OGG, or FLAC files from Android storage. There is also no first-run path that helps a beta user choose between importing local files, adding a debrid token, browsing Discover, or adding a scraper.

### Architecture

**New Files:**
- `data/import/LocalFileImporter.kt` — Hilt singleton. Copies selected `Uri`s into `context.filesDir/downloads/`, infers media type/format from MIME type and extension, creates safe filenames, and returns `ImportedLibraryItem` results.
- `data/import/ImportedLibraryItem.kt` — Result model containing title, author, media type, format, copied path, size, and warnings.
- `ui/screens/onboarding/OnboardingScreen.kt` — Lightweight first-run choice screen with actions: Import Files, Add Debrid Token, Browse Discover, Add Source.

**Modified Files:**
- `LibraryViewModel.kt` — Add `importFiles(uris)` and import progress state. Insert imported items through `LibraryRepository`.
- `LibraryScreen.kt` — Add an import action in the empty state and top-level library controls. Show import progress and per-file failures.
- `AppNavigation.kt` — Add optional onboarding route and import callbacks.
- `SettingsScreen.kt` — Add "Import local files" as a secondary action under Library/Storage.
- `UserSettingsEntity.kt` — Add `hasCompletedOnboarding: Boolean = false` only if onboarding needs to be persisted in Room; otherwise use DataStore/SharedPreferences.

### Key Design Decisions
- **Use Android Storage Access Framework** via `ActivityResultContracts.OpenMultipleDocuments`. No storage permission is required.
- **Copy into app-private downloads** rather than keeping fragile external `Uri` permissions as the primary playback path. Persistable URI permissions may still be taken as a fallback.
- **Metadata extraction V1 is filename-first**. Parse common `Title - Author`, `Author - Title`, and audiobook part naming patterns. Rich EPUB/PDF/audio metadata extraction can follow after reader foundations.
- **Duplicate handling** uses file hash when cheap, otherwise source identity `LOCAL_FILE:<normalized path/name/size>`.

### Edge Cases
| Condition | Handling |
|---|---|
| User selects unsupported file | Skip with visible warning; continue importing other files |
| Duplicate selected twice | Insert once; show duplicate count |
| File copy fails | Keep item out of library; show per-file error |
| Large file import | Copy on `Dispatchers.IO`, show progress, keep UI responsive |
| Multi-part audiobook import | Group files selected together when names share a natural-sort prefix |
| App killed mid-import | Already-copied files remain; partially inserted rows avoided by inserting after successful copy |

### Definition of Done

- [ ] Empty Library has a primary "Import Files" action.
- [ ] User can select multiple EPUB/PDF/audio files through Android's document picker.
- [ ] Supported files are copied into app-private storage and inserted as downloaded library items.
- [ ] Imported audiobooks can be played through the existing player.
- [ ] Imported EPUB/PDF files open through the reader route once B2 is implemented.
- [ ] Duplicate imports do not create duplicate library rows.
- [ ] Import failures are shown per file without crashing the batch.
- [ ] First-run screen gives clear choices: Import Files, Add Debrid Token, Browse Discover, Add Source.
- [ ] No broad storage permission is requested.
- [ ] Unit tests cover filename metadata parsing, duplicate detection, supported extension mapping, and multi-part grouping.

---

## B2a. EPUB Chapter Parser & WebView Rendering

### Current State
The reader (ReaderScreen.kt, ReaderViewModel.kt) strips all HTML from EPUBs with a regex `stripHtml()` and renders as plain `Text` composable at 16sp. Chapter structure, formatting, and images are all lost. Chapter navigation is non-functional (chapter indices hardcoded to 0 and 1). This is the single biggest blocker to the app being a usable ebook reader.

### Dependencies
```kotlin
// Epub parsing
implementation("nl.siegmann.epublib:epublib-core:3.1") {
    exclude(group = "org.slf4j", module = "slf4j-simple")
    exclude(group = "org.slf4j", module = "slf4j-log4j12")
}
implementation("org.slf4j:slf4j-android:2.0.7")

// AndroidX WebKit (safer WebView with crash-resilient process)
implementation("androidx.webkit:webkit:1.11.0")
```

### Architecture

**New Files:**
- `domain/epub/EpubParser.kt` — Interface: `suspend fun parse(filePath: String): EpubParseResult`
- `domain/epub/EpubLibParser.kt` — Implementation using nl.siegmann.epublib. Parsing pipeline: open ZIP → read OPF spine → extract chapter HTML → resolve resource paths. Error handling: malformed ZIP, missing OPF, DRM detection, corrupted individual chapters (skip, don't crash).
- `ui/components/EpubWebView.kt` — `@Composable` wrapping `AndroidView` + `WebView`. Loads chapter HTML with `file://` base URL for resource resolution. Sanitizes HTML (strips `<script>`, `onerror`/`onload`). Injects CSS from `ReaderCssProvider`.
- `domain/epub/ReaderCssProvider.kt` — Generates CSS string from `UserSettingsEntity` font preferences (`fontSize`, `fontFamily`) and app theme colors. Overrides external EPUB stylesheets. Supports embedded fonts from EPUB ZIP.

**Modified Files:**
- `ReaderViewModel.kt` — Injects `EpubParser`. On load: parse EPUB → populate chapter list. Exposes `currentChapterIndex`, `currentChapterContent`, `chapterTitle`. Save progress includes `chapterIndex` + intra-chapter scroll fraction.
- `ReaderScreen.kt` — Replaces `stripHtml()` + `Text` with `EpubWebView`. Chapter navigation via left/right tap zones advances chapter (not page). Top bar shows chapter title. Progress bar reflects chapter index / total chapters. Removes `stripHtml()` function entirely.
- `ProgressEntity.kt` — Add `chapterIndex: Int = 0` column.
- `AppDatabase.kt` — Bump version to 11, add `MIGRATION_10_11`: `ALTER TABLE progress ADD COLUMN chapter_index INTEGER NOT NULL DEFAULT 0`.

### Key Design Decisions
- **epublib-core 3.1** — Most mature Java EPUB library. Handles EPUB2 and most EPUB3. Parses content.opf, NCX/NAV ToC, and manifest.
- **WebView over native Compose** — EPUB HTML can be arbitrarily complex (tables, embedded fonts, SVGs). WebView handles all of this natively. Sandboxed with no JavaScript.
- **One chapter at a time** — Only the current chapter's HTML is loaded into memory. Chapter metadata (title, href, resourceBasePath) is kept for all chapters. This keeps memory usage under 150MB for 50MB+ EPUBs.
- **Progress fraction** — Calculated as `(chapterIndex + scrollFractionWithinChapter) / totalChapters`. Fully backward-compatible with the existing 0.0–1.0 `progress` column.

### Edge Cases
| Condition | Handling |
|---|---|
| File not found | Clear error with back navigation |
| Malformed EPUB (not a ZIP) | `EpubParseResult.Error` |
| Missing OPF or spine | Descriptive error message |
| DRM-protected EPUB | Detected via epublib encryption info; message shown, no crash |
| Corrupted individual chapter | Skipped; reader continues with next chapter |
| EPUB with no chapters (single spine entry) | `totalChapters == 1`; left/right taps do nothing; scroll tracking still works |
| Fixed-layout EPUB (FXL) | Detected; first pass shows message; full support deferred |
| Right-to-left text (Arabic, Hebrew) | `page-progression-direction` from OPF spine → inject `direction: rtl` CSS |
| Very large file (>500MB) | Confirmation dialog before parsing; cancellation via coroutine scope |
| Embedded audio/video (EPUB3) | Stripped before rendering |
| WebView crash | Fallback to error view |

### Definition of Done

**Core Functionality**
- [ ] EPUB files load and display formatted text in a WebView (no more `stripHtml()`)
- [ ] Chapter structure is extracted from the EPUB spine/content.opf (ordered list with titles)
- [ ] Chapter headings (h1–h6), paragraphs, bold, italic, blockquotes, lists, and tables render with styled formatting
- [ ] Embedded images render in WebView via extracted file:// resources
- [ ] The app's dark theme colors (background, text, accent) are applied to the WebView CSS
- [ ] `fontSize` and `fontFamily` from `UserSettingsEntity` drive the WebView's text appearance
- [ ] External EPUB stylesheets are stripped; inline styles are preserved but background/text color is overridden

**Chapter Navigation**
- [ ] User can navigate to the next chapter via right-half tap
- [ ] User can navigate to the previous chapter via left-half tap
- [ ] Navigation is clamped at chapter 0 and chapter (totalChapters - 1)
- [ ] Chapter title in the top bar updates immediately on navigation
- [ ] Progress bar at the top reflects `chapterIndex / totalChapters`

**Progress Persistence**
- [ ] Reading position (chapter index + intra-chapter scroll fraction) is saved on every chapter change
- [ ] Reading position is saved on reader close
- [ ] On reopening the same EPUB, the reader resumes at the saved chapter
- [ ] `lastOpenedAt` on the `LibraryItemEntity` is updated when the reader opens

**Error Handling**
- [ ] File not found: shows clear error with back navigation
- [ ] Malformed EPUB: shows descriptive error
- [ ] DRM-protected EPUB: shows message explaining DRM is unsupported (no crash)
- [ ] Corrupted individual chapter: chapter is skipped; reader continues
- [ ] Empty EPUB (no spine entries): shows descriptive error
- [ ] WebView initialization failure: falls back to a plain-text or error view

**Database**
- [ ] Room migration 10→11 adds `chapter_index INTEGER NOT NULL DEFAULT 0` to `progress` table
- [ ] Existing progress rows are preserved (default 0)
- [ ] `ProgressEntity` and `Progress.kt` domain model both include `chapterIndex`

**Technical Quality**
- [ ] `EpubLibParser` is a Hilt-injected singleton behind the `EpubParser` interface
- [ ] EPUB parsing runs on `Dispatchers.IO` via `withContext`
- [ ] `EpubWebView` Composable respects Android lifecycle (factory/dispose)
- [ ] ProGuard rules added for epublib and javax.xml
- [ ] EPUB temporary image directory cleaned up on reader close
- [ ] Unit tests for `EpubLibParser` with a small fixture EPUB
- [ ] Unit tests for `ReaderCssProvider.generateCss()` validating correct color injection
- [ ] Unit tests for chapter index clamping in `ReaderViewModel`

**Non-functional**
- [ ] EPUBs up to 100MB parse in under 3 seconds on a mid-range device
- [ ] Chapter navigation (next/previous) feels instantaneous (<200ms)
- [ ] Memory usage for a 50MB EPUB stays under 150MB total heap
- [ ] No ANR risk — all I/O is off the main thread
- [ ] The `stripHtml()` function is removed from `ReaderScreen.kt`
- [ ] `TODO.md` entries for EPUB parsing and chapter rendering are marked `[x]`

---

## B2b. PDF Renderer

### Current State
`ReaderViewModel.loadPdf()` contains only commented `PdfRenderer` scaffolding and sets `totalPages = item.pageCount`. `ReaderScreen` displays a page-number placeholder instead of rendering actual pages. PDF users cannot read real content, zoom, or resume accurately.

### Architecture

**New Files:**
- `domain/pdf/PdfPageRenderer.kt` — Hilt singleton wrapping Android `PdfRenderer`. Opens app-private files from `localFilePath`, exposes page count, renders pages to bitmaps, and closes descriptors safely.
- `ui/components/PdfPageView.kt` — Compose component that displays the rendered bitmap with pinch-to-zoom and pan support.

**Modified Files:**
- `ReaderViewModel.kt` — Inject `PdfPageRenderer`. On PDF load, open file, populate `totalPages`, restore saved `currentPage`, and expose current page bitmap state.
- `ReaderScreen.kt` — Replace PDF placeholder with `PdfPageView`, next/previous page controls, page counter, and loading/error states for page rendering.
- `ProgressEntity.kt` — Reuse `currentPage`; add separate scroll/zoom fields only if needed after V1.
- `LibraryRepository.kt` — Ensure `saveProgress()` can persist current page separately from audiobook `positionMs`.

### Key Design Decisions
- **Use platform `PdfRenderer`** to avoid a large third-party PDF dependency for V1.
- **Render one page at a time** with a small memory cache for current/previous/next pages.
- **Page-based progress** stores `currentPage / totalPages`, preserving the existing normalized progress model.
- **Zoom/pan is local UI state** in V1; persisted zoom is deferred.

### Edge Cases
| Condition | Handling |
|---|---|
| File missing or unreadable | Show reader error with back action |
| Encrypted/password PDF | Show "Encrypted PDFs are not supported yet" |
| Very large pages | Render at bounded bitmap dimensions to avoid OOM |
| Page render failure | Show per-page error and allow next/previous navigation |
| Page count is zero | Show descriptive error, no crash |
| Rotation/config change | Preserve current page through ViewModel state |

### Definition of Done

- [ ] PDF files render actual page images using Android `PdfRenderer`.
- [ ] Reader shows the correct page count from the PDF file, not stale metadata.
- [ ] User can go to next/previous page by controls or tap zones.
- [ ] Page navigation is clamped between page 1 and total pages.
- [ ] Current page is saved on page change and restored on reopen.
- [ ] Normalized progress is calculated from current page and total page count.
- [ ] Pinch-to-zoom and pan work without moving to another page accidentally.
- [ ] Missing, corrupted, encrypted, or zero-page PDFs show clear errors.
- [ ] Rendering runs off the main thread and does not cause ANRs.
- [ ] Bitmap memory is bounded; previous rendered pages are recycled or evicted.
- [ ] Unit tests cover page progress math and page clamping.
- [ ] A manual test with a multi-page PDF verifies render, navigation, rotate, close, and reopen.

---

## B3. Foreground Download Service with Progress Notification

### Current State
Downloads happen silently with zero user feedback. `AppStorageDownloader.downloadToAppStorage()` accepts an `onProgress: (Float) -> Unit` callback that fires during byte-stream reading, but all 5 call sites in `DebridDownloadRetryWorker` omit this parameter entirely. Users have no idea if downloads are progressing, how fast, or when they'll finish.

### Architecture

**New Files:**
- `domain/download/DownloadService.kt` — `@AndroidEntryPoint` foreground service. Receives Intents (START/CANCEL/PROGRESS/COMPLETE/FAIL). Manages active download state in `ConcurrentHashMap<Long, DownloadProgressState>`. Starts foreground notification via `startForeground()`.
- `domain/download/DownloadNotificationManager.kt` — Creates notification channel `forge_downloads` (IMPORTANCE_LOW, no sound). Builds group summary + per-item child notifications with progress bars, speed, ETA, cancel action, and tap-to-open PendingIntent.
- `domain/download/DownloadServiceBinder.kt` — Hilt-injected helper class. Constructs and sends typed Intents to `DownloadService`. Methods: `startDownload(itemId, title)`, `notifyProgress(itemId, progress, bytesRead, totalBytes)`, `completeDownload(itemId)`, `failDownload(itemId, errorMessage)`, `cancelDownload(itemId)`.
- `domain/download/DownloadProgressState.kt` — Data class for in-memory progress: `itemId`, `title`, `progress: Float`, `bytesRead: Long`, `totalBytes: Long`, `speedBytesPerSec: Long`, `etaSeconds: Long`, `isCancelled: Boolean`. Includes inner `SpeedTracker` class (ring buffer, 10 samples max).
- `domain/download/DownloadCancellations.kt` — Singleton object with `ConcurrentHashMap<Long, Boolean>` for cancellation tokens accessible from both service and worker.

**Modified Files:**
- `AndroidManifest.xml` — Add `<service android:name=".domain.download.DownloadService" android:exported="false" android:foregroundServiceType="dataSync" />` and `<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />`.
- `ForgeAndFableApp.kt` — Inject `DownloadNotificationManager`, call `createChannels()` in `onCreate()`.
- `DebridDownloadRetryWorker.kt` — Inject `DownloadServiceBinder`. Wire `onProgress` lambda to all 5 `downloadToAppStorage()` call sites. Add cancellation check before each item. Add `onStopped()` cleanup. Audio-parts downloads report cumulative aggregate progress.
- `MainActivity.kt` — Handle deep-link intent extra from notification tap (navigate to library tab).

**Unchanged Files:**
- `AppStorageDownloader.kt` — `onProgress` parameter already exists; no changes needed.
- `AppDatabase.kt` — No schema change (transient progress, no new columns).
- `LibraryItemEntity.kt` — No new fields needed (existing `downloadStatus` suffices).

### Key Design Decisions
- **Foreground Service** rather than WorkManager `setForeground()` — Full control over notification lifecycle, cancellation actions, and tap-to-open behavior. WorkManager's `setForegroundInfo()` is limited to a static `ForegroundInfo` — can't update progress dynamically.
- **Group summary notification** with individual child notifications — Android groups notifications under a parent. Gives at-a-glance state ("Downloading 3 items") plus per-item progress bars and cancel buttons.
- **In-memory progress, no Room column** — Progress updates every ~64KB at multi-MB/s speeds means hundreds of writes per second to Room. Store progress in service's in-memory `ConcurrentHashMap` only. Persist final status (DOWNLOADED/FAILED) as already done.
- **`START_STICKY`** — If the process is killed mid-download, the service restarts. The worker resumes processing on the next WorkManager cycle.

### Edge Cases
| Condition | Handling |
|---|---|
| App killed mid-download | Service restarts with `START_STICKY`; worker resumes on next WorkManager cycle; notification shows recovery state |
| Network lost mid-download | `IOException` caught, failure reported to notification, worker retries with backoff |
| WiFi → Mobile transition (mobile downloads disabled) | Worker stopped by WorkManager constraint, `onStopped()` cleans up notification |
| Storage full | `IOException` caught, error message shown in notification |
| Content-Length unknown | Indeterminate progress bar shown; no speed/ETA displayed |
| Very fast downloads (<1 second) | Notification still shows, transitions through start → complete in rapid succession |
| Zero-byte files | `onProgress(1f)` at end → complete notification with 0 bytes shown |
| Concurrent downloads | Each item gets its own child notification under group summary |
| Rapid progress updates | Throttled to max 4 updates/sec to prevent notification spam |

### Definition of Done

**Core Functionality**
- [ ] `DownloadService` class exists, extends `Service`, annotated with `@AndroidEntryPoint`
- [ ] `DownloadNotificationManager` class exists, creates notification channel on app startup
- [ ] `DownloadServiceBinder` class exists, provides type-safe Intent-sending methods
- [ ] `DownloadProgressState` data class exists with all required fields
- [ ] `SpeedTracker` class exists and produces accurate speed/ETA values
- [ ] `DownloadCancellations` object exists, accessible from both service and worker

**Worker Integration**
- [ ] `DebridDownloadRetryWorker` injects `DownloadServiceBinder`
- [ ] All five `downloadToAppStorage()` call sites pass `onProgress` lambda
- [ ] `downloadServiceBinder.startDownload()` called before each download begins
- [ ] `downloadServiceBinder.completeDownload()` called on each success path
- [ ] `downloadServiceBinder.failDownload()` called on each failure path
- [ ] Audio-parts downloads report cumulative (aggregate) progress, not per-part

**Notification Behavior**
- [ ] Notification channel `forge_downloads` created with `IMPORTANCE_LOW`, no sound
- [ ] When a download starts, a foreground notification appears with the book title
- [ ] Notification shows a determinate progress bar (fill 0% → 100%)
- [ ] Notification shows download speed (e.g., "2.4 MB/s")
- [ ] Notification shows ETA (e.g., "ETA 1m 23s"), or "Calculating..." when speed is unknown
- [ ] Notification shows downloaded/total bytes (e.g., "12.3 / 45.0 MB")
- [ ] When `contentLength` is unknown, progress bar is indeterminate, speed/ETA hidden
- [ ] When multiple items download concurrently, a group summary notification appears
- [ ] Group summary shows "Downloading N items" and per-item status
- [ ] Tapping the notification opens `MainActivity` at the library tab
- [ ] Each individual item notification has a Cancel action button

**Cancellation**
- [ ] Tapping Cancel on a notification stops that item's download
- [ ] The worker checks `DownloadCancellations.isCancelled()` before processing each item
- [ ] Cancelled items show "Cancelled" status briefly, then are removed
- [ ] Group summary updates immediately on cancellation

**Manifest**
- [ ] `DownloadService` declared in `AndroidManifest.xml` with `foregroundServiceType="dataSync"`
- [ ] `FOREGROUND_SERVICE_DATA_SYNC` permission added

**Edge Cases Verified**
- [ ] App killed mid-download: service restarts, worker resumes, notification re-appears
- [ ] Network lost mid-download: error reported, worker retries
- [ ] Storage full: error shown in notification
- [ ] Content-Length unknown: indeterminate bar, no speed/ETA
- [ ] Very fast downloads: notification still shows complete lifecycle
- [ ] Notification does not make sound, does not vibrate
- [ ] Notification cannot be swiped away while download is active

**Code Quality**
- [ ] No changes to `AppStorageDownloader.kt` (public API unchanged)
- [ ] No new Room migration required
- [ ] No new database columns added
- [ ] Throttle on progress updates prevents notification spam (>4 Hz)
- [ ] No memory leaks: `SpeedTracker` samples are capped at 10 entries

---

## Q2. Genre & Subject Discovery Browser

### Current State
The "Explore Genres" grid on the Discover screen is 4 hardcoded static items (Epic Fantasy, Historical, Grimdark, Audiobooks) with no-op `clickable` handlers. Audible returns `genres` per book and OpenLibrary returns `subjects` per work — both are currently discarded during entity mapping. `LibraryItemEntity` has no `genres` column, so there is nowhere to store this data.

### Architecture

**New Files:**
- `data/repository/GenreRepository.kt` — Hilt singleton. `fetchAllGenres()`: merges OpenLibrary curated subject list (~24 well-known subjects) with Audible genre names aggregated from trending results, deduplicates, returns sorted list. `browseGenre(genre, limit, offset)`: delegates to `OpenLibraryRepository.browseBySubject()`.

**Modified Files:**
- `LibraryItemEntity.kt` — Add `genres: String = ""` column (comma-separated).
- `LibraryItem.kt` — Add `val genres: List<String> = emptyList()`.
- `AppDatabase.kt` — Bump version to 11, add `MIGRATION_10_11`: `ALTER TABLE library_items ADD COLUMN genres TEXT NOT NULL DEFAULT ''`.
- `AudibleRepository.toLibraryItemEntity()` — Pass `genres?.joinToString(", ")` from `AudibleSearchResult`.
- `OpenLibraryRepository.search()` — Pass `result.subjects.joinToString(", ")` to `genres`.
- `OpenLibraryApi.kt` — Add `browseSubject(subject, limit, offset)` method: `GET https://openlibrary.org/subjects/{subject}.json?limit=N&offset=M`.
- `OpenLibraryModels.kt` — Add `OpenLibrarySubjectResponse`, `OpenLibrarySubjectWork`, `OpenLibrarySubjectAuthor` data classes.
- `OpenLibraryRepository.kt` — Add `browseBySubject(subject, limit, offset)` method.
- `DiscoverViewModel.kt` — Inject `GenreRepository`. New state fields: `genres`, `genresLoading`, `genresError`, `selectedGenre`, `genreResults`, `genreResultsLoading`, `genreResultsError`, `genreResultsPage`, `genreResultsHasMore`. New methods: `loadGenres()`, `onGenreSelected(genre)`, `loadMoreGenreResults()`, `clearGenreSelection()`.
- `DiscoverScreen.kt` — Remove static `Genre` data class and `genres` list. Replace with dynamic `DynamicGenreGrid` composable driven by `uiState.genres`. Add genre results view when `selectedGenre != null`. Genre results use existing `SearchResultCard`. "Load More" button. Back button to clear genre selection.
- `AppModule.kt` — Register `GenreRepository` binding.

### Key Design Decisions
- **OpenLibrary subject endpoint** — Already documented in `OpenLibraryApi.kt` code comments but never called. Format: `https://openlibrary.org/subjects/{subject}.json?limit=N`. Returns works with covers and metadata.
- **Curated genre list (~24 subjects)** — Well-known OpenLibrary taxonomy (fantasy, science_fiction, mystery, romance, horror, thriller, historical_fiction, biography, etc.) with emoji icon mapping.
- **Genre results quality-sorted** — Since results are inherently "on topic" (from a subject-specific endpoint), sorting is by cover presence + description richness, not text relevance. No need for full `DiscoverSearchRanker` text matching.
- **Caching** — Genre list cached in-memory in ViewModel (survives config changes). Refreshed on each fresh entry to Discover tab. Fallback curated list always available for offline.

### Edge Cases
| Condition | Handling |
|---|---|
| Network failure during genre fetch | Fallback curated list of 8+ genres shown with error banner |
| Empty genre results | "No results found for '[genre]'" with "Browse Other Genres" button |
| OpenLibrary returns 0 results | Normal empty state; user can try different genre |
| Load more reaches end | `hasMore` flag set to false; "Load More" button hidden |
| Genre name doesn't match curated list | `genreIconFor()` returns generic book icon |

### Definition of Done

**Data Layer**
- [ ] `LibraryItemEntity.kt`: `genres` column added with Room annotations
- [ ] `LibraryItem.kt`: `genres` field added to domain model
- [ ] `AppDatabase.kt`: version bumped to 11 with `MIGRATION_10_11` registered
- [ ] `AudibleRepository.toLibraryItemEntity()`: passes `genres` from `AudibleSearchResult`
- [ ] `OpenLibraryRepository.search()`: passes `subjects` from `OpenLibrarySearchResult` to `genres`

**API Layer**
- [ ] `OpenLibraryApi.kt`: `browseSubject(subject, limit, offset)` method implemented
- [ ] `OpenLibraryModels.kt`: `OpenLibrarySubjectResponse`, `OpenLibrarySubjectWork`, `OpenLibrarySubjectAuthor` data classes added
- [ ] `AudibleRepository.kt`: `fetchPopularGenres(limit)` method added

**Repository Layer**
- [ ] `GenreRepository.kt`: new file created with `fetchAllGenres()` and `browseGenre()` methods
- [ ] `AppModule.kt`: `GenreRepository` DI binding added
- [ ] `GenreItem` data class defined

**ViewModel**
- [ ] `DiscoverUiState`: `genres`, `genresLoading`, `genresError`, `selectedGenre`, `genreResults`, `genreResultsLoading`, `genreResultsError`, `genreResultsPage`, `genreResultsHasMore` fields added
- [ ] `DiscoverViewModel`: `GenreRepository` injected into constructor
- [ ] `DiscoverViewModel.loadGenres()`: fetches genre list with fallback
- [ ] `DiscoverViewModel.onGenreSelected(genre)`: initiates genre browse
- [ ] `DiscoverViewModel.loadMoreGenreResults()`: pagination support
- [ ] `DiscoverViewModel.clearGenreSelection()`: returns to Discover default view
- [ ] Fallback genre list (8+ items) defined in ViewModel for offline/failure states

**UI**
- [ ] `DiscoverScreen.kt`: static `Genre` data class and `genres` list removed
- [ ] `DiscoverScreen.kt`: dynamic genre grid rendered from `uiState.genres`
- [ ] `DiscoverScreen.kt`: genre results view rendered when `uiState.selectedGenre != null`
- [ ] `DiscoverScreen.kt`: "Load More" button for genre pagination
- [ ] `DiscoverScreen.kt`: loading indicator for genre loading state
- [ ] `DiscoverScreen.kt`: error banner for genre fetch failures
- [ ] `DiscoverScreen.kt`: back/close button to clear genre selection
- [ ] Genre icon mapping function provides appropriate emojis for ~20+ genres
- [ ] Genre results use consistent `SearchResultCard` styling

**Integration & Polish**
- [ ] Genre results passed to `DiscoverResultDeduper.dedupe()` before display
- [ ] Genre results sorted by quality (cover presence + metadata richness)
- [ ] Tapping a genre result card calls `viewModel.selectSearchResult(item)` → opens BookDetail
- [ ] Tapping a genre card while viewing genre results triggers a fresh browse for that genre
- [ ] Empty state messaging: "No results found for '[genre]'" with a "Browse Other Genres" button
- [ ] Offline state: fallback curated genres always shown

---

## B5. Backup & Restore

### Current State
Zero backup mechanism exists. All user data — library, progress, settings, scraper configs — lives only in the local Room database (`forge_and_fable.db`, version 10). If the app is uninstalled, everything is lost. There is no way to sync between devices.

### Architecture Decision: Manual JSON Export/Import

Android Auto Backup does NOT support cross-device sync (it restores only on the same device). Manual JSON export/import is the only viable path for true cross-device backup:

| Factor | Android Auto Backup | Manual JSON Export/Import |
|---|---|---|
| Cross-device sync | Not supported | File can be shared via any transport |
| API token handling | Device-bound encryption; tokens would fail to decrypt on new device | Tokens explicitly excluded; user re-enters on new device |
| Conflict resolution | Non-existent (blind overwrite) | Full comparison + user dialog |
| Corruption handling | Silent | Checksum + schema validation rejects corrupted files |
| Large library quota | 25 MB platform quota | No quota; GZip-compressed, user-saved |

**New Files:**
- `data/backup/BackupDto.kt` — `@Serializable` data classes for the backup file format: `BackupManifest` (formatVersion, appVersionName, appVersionCode, databaseVersion, exportedAt, checksum), `LibraryItemBackupDto`, `ProgressBackupDto`, `UserSettingsBackupDto`, `ScraperConfigBackupDto`, `PlaybackSpeedOverrideBackupDto`.
- `data/backup/BackupExportUseCase.kt` — Reads all entities from DAOs (sync/suspend methods), maps to DTOs, serializes to GZip JSON, writes to a `Uri`. Returns `Flow<Float>` for progress. Excludes API tokens entirely.
- `data/backup/BackupImportUseCase.kt` — Reads and parses GZip JSON from a `Uri`. Validates checksum (SHA-256). Validates schema. Resolves conflicts. Writes to Room inside a `@Transaction`. Returns `Flow<Float>` for progress.
- `data/backup/BackupChecksum.kt` — SHA-256 computation utility for integrity verification.
- `data/backup/BackupSchemaValidator.kt` — Lightweight structural validation: items must have non-blank title, progress must reference valid item IDs, userSettings must be an object.

**Modified Files:**
- `LibraryItemDao.kt` — Add `getAllSync(): List<LibraryItemEntity>` (suspend).
- `ProgressDao.kt` — Add `getAllSync(): List<ProgressEntity>` (suspend).
- `ScraperConfigDao.kt` — Add `getAllSync(): List<ScraperConfigEntity>` (suspend).
- `PlaybackSpeedOverrideDao.kt` — Add `getAllSync(): List<PlaybackSpeedOverrideEntity>` (suspend).
- `LibraryRepository.kt` — Add transactional import method wrapping all inserts.
- `SettingsViewModel.kt` — Inject `BackupExportUseCase`, `BackupImportUseCase`. Add `BackupState` sealed class (Idle/Exporting/Importing/Complete/Error) and `StateFlow`. Wire `createBackup(uri)` and `restoreBackup(uri)`.
- `SettingsScreen.kt` — Add "Backup & Restore" section with `LinearProgressIndicator`, "Create Backup" button (CreateDocument launcher), "Restore from Backup" button (OpenDocument launcher), conflict resolution dialog, post-restore summary.
- `res/xml/backup_rules.xml` — Add `<exclude domain="file" path="forge_backup/" />`.
- `res/xml/data_extraction_rules.xml` — Add same exclusion.

### Conflict Resolution Strategy
- **Match on `source + sourceId`**: Merge metadata; newer progress wins; bit fields OR'd.
- **Match on `title + author` (fallback)**: Show user dialog per-item with: Keep Existing / Replace with Backup / Keep Both (rename backup item).
- **No match**: Insert as new item.

### Data Included / Excluded
| Included | Excluded |
|---|---|
| Library metadata (all columns) | TorBox API token (`forge_torbox_secure.xml`) |
| Reading/playback progress | Real-Debrid API token (`forge_real_debrid_secure.xml`) |
| User settings | Downloaded content files |
| Scraper configurations | Cover image cache (Coil) |
| Playback speed overrides | — |

Downloaded files are NOT included. Only metadata to re-download them (torrent IDs, file IDs, remote URLs) is preserved. After restore, `downloadStatus` is reset to `NONE` and `localFilePath` is nulled (device-specific paths). User is prompted to re-download.

### Edge Cases
| Condition | Handling |
|---|---|
| Corrupted backup file | Layer 1: GZip decompression fails → caught immediately. Layer 2: JSON parse fails → caught. Layer 3: SHA-256 mismatch → aborted with message. Layer 4: Schema validation fails → aborted with specific error. |
| App killed mid-import | Room `@Transaction` is atomic — rolled back, no partial data committed |
| Backup from future DB version | Version comparison; if backup DB version > current, refuse import with "update app" message |
| Import same backup twice | Conflict resolution detects all items exist + identical; "library already up to date" message |
| API tokens missing after cross-device restore | One-time prompt: "Your backup was created with TorBox enabled. Please re-enter your API key." |
| Large library (1000+ items) | JSON streamed through GZip; <30s for 1000 items. Background via WorkManager for >500 items. |

### Definition of Done

**Core Functionality**
- [ ] User can tap "Create Backup" in Settings, choose a save location via system file picker, and a `.ffbackup` file is saved containing all library items, progress, settings, scraper configs, and playback speed overrides.
- [ ] The backup process shows a determinate progress indicator (percentage or item count) during export.
- [ ] User can tap "Restore from Backup" in Settings, select a `.ffbackup` file via system file picker, and all backed-up data is merged into the current library.
- [ ] The restore process shows a determinate progress indicator during import.
- [ ] After successful restore, a summary is shown listing items imported, items merged, items needing re-download, and any warnings.

**Data Integrity**
- [ ] Items matched by `source` + `sourceId` are merged according to documented merge rules (no duplicates created).
- [ ] Items matched by `title` + `author` (fallback) trigger a user conflict-resolution dialog with Keep Existing / Replace with Backup / Keep Both options.
- [ ] The backup file includes a SHA-256 checksum. On import, the checksum is verified and the import is aborted with a clear error message if it does not match.
- [ ] A backup created on a specific database version imports correctly into the same version and into versions up to 5 versions ahead (forward compatibility via default values).

**Exclusions & Security**
- [ ] The backup file contains NO API tokens (TorBox or Real-Debrid). The export schema explicitly has no field for tokens.
- [ ] After restore on a different device where debrid services are enabled but tokens are missing, the user is informed and directed to enter their API keys.
- [ ] Downloaded audio/ebook files are NOT included in the backup. Only metadata needed to re-download them (torrent IDs, file IDs, remote URLs) is preserved.
- [ ] The backup rules XML files are updated to exclude the `forge_backup/` directory from Android Auto Backup.

**Error Handling**
- [ ] Attempting to import a backup from a database version higher than the current app version shows a clear error message telling the user to update the app.
- [ ] Importing a corrupted or non-backup file results in a clear error message (not a crash) — covers GZip failure, JSON parse failure, and schema validation failure.
- [ ] If the app is killed mid-import, the database remains in its pre-import state (atomic Room transaction rollback).
- [ ] Importing the same backup file twice produces no duplicates and shows a "library already up to date" message.

**Large Library Handling**
- [ ] A library with 1000 items can be exported and imported without an OutOfMemoryError. JSON is streamed through GZip, not held entirely in memory during write.
- [ ] Export/import of 1000 items completes within 30 seconds on a mid-range device.

**UI/UX**
- [ ] The "Backup & Restore" section is visible in the Settings screen and accessible without navigating through nested menus.
- [ ] The last backup timestamp is shown in the UI (persisted to SharedPreferences, not Room, so it survives a database wipe).
- [ ] The backup file is saved with a timestamped filename (e.g., `ForgeAndFable_backup_2026-06-09.ffbackup`) as the default suggestion in the file picker.

**Testing**
- [ ] `BackupDtoSerializationTest`: Verify round-trip JSON serialization/deserialization of all backup DTOs for all enum values.
- [ ] `BackupSchemaValidatorTest`: Verify that missing `title`, orphaned progress references, and non-object `userSettings` are all detected and rejected.
- [ ] `ConflictResolverTest`: Verify merge behavior for source-match, title-match-fallback, newer progress wins, bit field merge rules.
- [ ] `BackupImportUseCaseTest`: Verify atomic transaction — inject failure mid-import and confirm no partial data committed.

---

## P1. End-of-Chapter Sleep Timer

### Current State
The sleep timer supports only fixed-minute presets (15/30/45/60) via a countdown coroutine in `ForgePlayerManager.setSleepTimer(minutes)`. The #1 most-requested audiobook player feature is "Stop at end of chapter." Chapter tracking already exists — `ForgePlayerManager.updateProgressIfReady()` recalculates `currentChapterIndex` every 1 second during playback.

### Architecture

**New Files:**
- `domain/player/SleepTimerPreset.kt` — Sealed interface:
  ```kotlin
  sealed interface SleepTimerPreset {
      data object Off : SleepTimerPreset
      data class FixedDuration(val minutes: Int) : SleepTimerPreset
      data object EndOfChapter : SleepTimerPreset
  }
  ```

**Modified Files:**
- `PlaybackState` (in `ForgePlayerManager.kt`) — Add two new fields: `sleepTimerIsEndOfChapter: Boolean = false`, `sleepTimerChapterTargetIndex: Int = -1`.
- `ForgePlayerManager.setSleepTimer()` — Signature changed from `(Int?)` to `(SleepTimerPreset)`. Three branches: Off clears timer; FixedDuration starts countdown coroutine (existing behavior); EndOfChapter sets `sleepTimerIsEndOfChapter = true`, snapshots `currentChapterIndex` to `sleepTimerChapterTargetIndex`. If called when `hasChapters == false`, logs warning and treats as Off.
- `ForgePlayerManager.updateProgressIfReady()` — After computing `currentChapterIndex`, checks: if `sleepTimerIsEndOfChapter && currentChapterIndex > sleepTimerChapterTargetIndex` → calls `pause()` + `clearSleepTimer()`.
- `ForgePlayerManager.onPlaybackStateChanged(STATE_ENDED)` — If `sleepTimerIsEndOfChapter` is active, calls `clearSleepTimer()` (playback already ends naturally).
- `ForgePlayerManager.clearSleepTimer()` — Cancels any active `sleepTimerJob`, resets all sleep fields including both new fields to defaults.
- `PlaybackUx.sleepTimerStatus()` — Signature changed to accept `PlaybackState`. Returns `"Stops after chapter"` when `sleepTimerIsEndOfChapter == true`.
- `PlayerViewModel.setSleepTimer()` — Signature changed from `(Int?)` to `(SleepTimerPreset)`.
- `PlayerScreen.PlaybackOptions` — Callback signature changed. Sleep timer chip row: insert "End of Chapter" chip between "Off" and first minute chip. Chip only rendered when `state.hasChapters` is true. Selected logic updated so only one chip (Off, EndOfChapter, or one minute value) is highlighted at a time.

**No Changes Needed:**
- `PlaybackProgressTracker.kt` — Sleep timer clearing itself updates `PlaybackState`, which the tracker already observes.
- `UserSettingsEntity` — No new fields for initial implementation (default sleep timer setting deferred).
- `SettingsScreen` / `SettingsViewModel` — No changes for initial implementation.

### Key Design Decisions
- **Sealed interface over sentinel value** — `SleepTimerPreset` is type-safe, exhaustive in `when`, and self-documenting. A sentinel value like `-1` would pollute `Int?` and could slip through to duration calculations.
- **Piggybacks on existing 1-second ticker** — No extra coroutine for end-of-chapter detection. `updateProgressIfReady()` already fires every 1 second and computes `currentChapterIndex`. Adding a check for chapter change adds negligible overhead.
- **`STATE_ENDED` listener for last chapter** — When playback naturally ends on the final chapter, the `onPlaybackStateChanged` listener fires and clears the timer. No extra polling needed.

### Edge Cases
| Condition | Handling |
|---|---|
| No chapters parsed for current file | "End of Chapter" chip hidden in UI. If called programmatically, logged warning + treated as Off. |
| Last chapter, reaches end of file | `STATE_ENDED` listener clears timer |
| Chapter data replaced while timer active | Acceptable known limitation for v1: target index may no longer correspond to same logical chapter |
| Rapid switching between presets | Each `setSleepTimer()` call cancels previous state cleanly before applying new state |
| Process death | Timer state is transient; resets on process death (same as existing fixed-minute timer) |

### Definition of Done

**Code Changes**
- [ ] `SleepTimerPreset` sealed interface created in `domain/player/SleepTimerPreset.kt`.
- [ ] `PlaybackState` has two new fields: `sleepTimerIsEndOfChapter: Boolean` and `sleepTimerChapterTargetIndex: Int`.
- [ ] `ForgePlayerManager.setSleepTimer()` signature changed to accept `SleepTimerPreset` instead of `Int?`; three branches (Off, FixedDuration, EndOfChapter) implemented.
- [ ] `ForgePlayerManager.updateProgressIfReady()` includes end-of-chapter detection: pauses and clears timer when `currentChapterIndex` advances past the target.
- [ ] `ForgePlayerManager.onPlaybackStateChanged` listener clears end-of-chapter timer on `STATE_ENDED`.
- [ ] `ForgePlayerManager.clearSleepTimer()` resets all sleep fields including the two new ones.
- [ ] All `.copy()` calls on `PlaybackState` that touch sleep fields include the new fields with appropriate values.
- [ ] `PlaybackUx.sleepTimerStatus()` accepts `PlaybackState` and returns `"Stops after chapter"` when end-of-chapter is active.
- [ ] `PlayerViewModel.setSleepTimer()` signature changed to accept `SleepTimerPreset`.
- [ ] `PlayerScreen` — "End of Chapter" chip added to the sleep timer chip row, conditionally rendered when `state.hasChapters` is true.
- [ ] `PlayerScreen` — chip `selected` logic updated so only one chip is highlighted at a time.
- [ ] `PlayerScreen` — sleep status label reflects new `PlaybackUx.sleepTimerStatus(state)`.

**Behavior**
- [ ] "End of Chapter" chip appears only when the current audiobook has parsed chapters.
- [ ] Tapping "End of Chapter" activates it and highlights the chip.
- [ ] Playback pauses automatically within ~1 second after the current chapter's start time is passed (chapter index advances).
- [ ] On the last chapter, playback pauses when the file reaches `STATE_ENDED`.
- [ ] Activating end-of-chapter cancels any running fixed-minute timer.
- [ ] Activating a fixed-minute timer cancels the end-of-chapter timer.
- [ ] Tapping "Off" clears the end-of-chapter timer.
- [ ] Calling `stop()` clears the end-of-chapter timer.
- [ ] If `setSleepTimer(EndOfChapter)` is called when the file has no chapters, the call is logged as a warning and the timer stays off (no zombie state).

**Edge Cases**
- [ ] No crash or stuck state if user rapidly taps between presets.
- [ ] No crash if chapters are loaded dynamically while end-of-chapter is active.
- [ ] No memory leak: end-of-chapter mode does not launch a separate coroutine.
- [ ] Process death: timer resets (consistent with existing behavior).

**Tests**
- [ ] Unit tests covering: end-of-chapter with no chapters, records current chapter index, fires on chapter advance, does not fire on same chapter, does not fire on rewind, fires on last chapter via STATE_ENDED, replaced by fixed duration, replaced by end-of-chapter, cleared by Off, cleared by stop. (10 test cases)
- [ ] Existing tests (`PlaybackUxTest`, `ResumeRewindResolverTest`, `PlaybackSpeedResolverTest`) continue to pass without modification.

---

## B4. Storage Management Dashboard

### Current State
The app downloads audiobooks and ebooks via `AppStorageDownloader` to `context.filesDir/downloads/`, but provides zero visibility into storage consumption — no total size, no per-item sizes, no way to clear old downloads. `LibraryViewModel.removeItem()` deletes the database row but leaves the file on disk (orphaned).

### Architecture

**New Files:**
- `data/storage/StorageManager.kt` — Hilt singleton. Wraps `java.io.File` operations on `context.filesDir/downloads/`. Methods: `totalDownloadSizeBytes()`, `fileSizeBytes(absolutePath)`, `deleteFile(absolutePath)`, `deleteAllDownloads()`, `countFiles()`. All I/O on `Dispatchers.IO`.

**Modified Files:**
- `LibraryItemDao.kt` — New queries:
  - `@Query("SELECT * FROM library_items WHERE download_status = 'DOWNLOADED' ORDER BY last_opened_at DESC")` — `getDownloadedItems(): Flow<List<LibraryItemEntity>>`
  - `@Query("SELECT COUNT(*) FROM library_items WHERE download_status IN ('QUEUED','WAITING','READY','DOWNLOADING')")` — `countActiveDownloads(): Flow<Int>`
  - `@Query("UPDATE library_items SET download_status = 'NONE', local_file_path = NULL, download_error = NULL WHERE id = :itemId")` — `clearDownloadStateForItem(itemId: Long)`
  - `@Query("UPDATE library_items SET download_status = 'NONE', local_file_path = NULL, local_part_paths = NULL, download_error = NULL WHERE download_status = 'DOWNLOADED'")` — `clearAllDownloadStates()`
- `LibraryRepository.kt` — Add wrapper methods for new DAO queries.
- `SettingsViewModel.kt` — Inject `LibraryRepository` + `StorageManager`. Add `StorageState` data class: `totalSizeBytes`, `downloadedItemCount`, `activeDownloadCount`, `isScanning`, `isClearing`, `isClearingItem`, `error`. Methods: `scanStorage()`, `clearAllDownloads()`, `clearSingleDownload(itemId, path)`, `showClearAllConfirmation()`, `dismissClearAllConfirmation()`.
- `SettingsScreen.kt` — Add `StorageSection` composable (inline or separate file). Auto-scans on first display via `LaunchedEffect(Unit)`. Shows: total size in MB/GB, downloaded item count, active download count. "Clear All" button with confirmation dialog. Per-item list with title, format, file size, delete button. Loading spinner during scan/clear. Error text for failures.
- `AppModule.kt` — Add `provideStorageManager` provider.

**No Changes Needed:**
- No storage permissions (app-private internal storage).
- No database migration.

### Guardrails
- "Clear All" button **disabled** when `activeDownloadCount > 0`. Message: "Y items currently downloading — clearing disabled during downloads."
- Per-item delete button **disabled** if item's `downloadStatus` is `QUEUED/WAITING/READY/DOWNLOADING`.
- Scan, clear-all, and per-item clear operations are mutually exclusive (flags prevent overlap).

### Edge Cases
| Condition | Handling |
|---|---|
| Items currently being downloaded | Buttons disabled; count shown |
| Files deleted externally (by user) | On-disk size returns 0; item can be "cleared" from list without error |
| Partial downloads (interrupted) | Not in DOWNLOADED list; partial file contributes to total size → "Clear All" cleans it |
| Multi-part downloads | `localPartPaths` — all parts deleted together |
| Very large libraries (50+ downloaded items) | List loads with expand toggle if >20 items |
| Item currently playing while user clears it | Deferred to V1: block delete if item is actively playing |

### Definition of Done

**Core Functionality**
- [ ] **Total storage size**: The Settings screen displays the total size of all files in `app/filesDir/downloads/` in human-readable format (MB/GB).
- [ ] **Downloaded item count**: The number of items with `downloadStatus == DOWNLOADED` is displayed.
- [ ] **Active download count**: A count of items with in-progress status is displayed.
- [ ] **Clear all downloads**: A "Clear All Downloads" button triggers a confirmation dialog. On confirm:
  - [ ] All files in the downloads directory are deleted.
  - [ ] All matching library items have `localFilePath` and `localPartPaths` set to `null`.
  - [ ] All matching library items have `downloadStatus` set to `NONE` and `downloadError` set to `null`.
  - [ ] The UI refreshes to show 0 B / 0 items.
- [ ] **Per-item details**: Each downloaded item shows its title, format, and actual on-disk file size.
- [ ] **Per-item delete**: Each item has a delete action (icon button). On tap:
  - [ ] The item's file(s) on disk are deleted.
  - [ ] The item's DB row is updated (path nulled, status reset).
  - [ ] The item disappears from the list.
  - [ ] Total size recalculates immediately.

**Guardrails**
- [ ] **Active download guard**: The "Clear All" button is disabled when any item has an in-progress download status.
- [ ] **Per-item delete guard during download**: Items with in-progress download status do not show the delete button.
- [ ] **Concurrent operation guard**: Scan, clear-all, and per-item clear operations are mutually exclusive.
- [ ] **No storage permissions required**: The feature works without any runtime permission requests.
- [ ] **Filesystem robustness**: Deletion handles missing files gracefully; errors surfaced in UI without crashing.

**Edge Cases**
- [ ] **Externally deleted files**: Items whose files were deleted outside the app show 0 B and can be "cleared" without error.
- [ ] **Partial / orphaned files**: Total size includes all files in download directory; Clear All cleans them.
- [ ] **Multi-part downloads**: Items with `localPartPaths` have all parts deleted.
- [ ] **Large libraries**: Feature does not block UI thread (all I/O on `Dispatchers.IO`). Works correctly with 50+ downloaded items.
- [ ] **Empty state**: When nothing is downloaded, shows "No downloads yet" or 0 B / 0 items (no crash).

**UI / UX**
- [ ] **Human-readable sizes**: All sizes displayed as B, KB, MB, GB with appropriate precision.
- [ ] **Loading indicator**: Spinner shows during initial scan and during clear operations.
- [ ] **Confirmation dialog**: Clear All shows modal dialog with cancel option, listing count and total size.
- [ ] **Error feedback**: Failures surface as inline error text, not toasts.
- [ ] **Settings save**: The "Storage" section is NOT part of the "Save Settings" button flow (storage actions are immediate).

**Non-Functional**
- [ ] No regressions: existing settings continue to work identically.
- [ ] No memory leaks: all `viewModelScope.launch` coroutines properly scoped.
- [ ] Compilation: project compiles with standard build command.
- [ ] Unit tests: `formatFileSize()` has parameterized tests.

---

## P2. Reading Goals with Visual Progress Tracking

### Current State
No mechanism to set daily/weekly targets for pages or listening time. `StatsCalculator` already computes weekly aggregates (pages read, time listened). `UserSettingsEntity` is a singleton row for persistent preferences.

### Architecture

**Modified Files:**
- `UserSettingsEntity.kt` — Add 4 new fields: `dailyPageGoal: Int = 0`, `dailyMinutesGoal: Int = 0`, `weeklyPageGoal: Int = 0`, `weeklyMinutesGoal: Int = 0`. All default to `0` (no goal).
- `AppDatabase.kt` — Bump version to 11. Add `MIGRATION_10_11`: Four `ALTER TABLE user_settings ADD COLUMN ... INTEGER NOT NULL DEFAULT 0` statements.
- `StatsCalculator.kt` — `StatsSummary` gains `dailyPagesRead: Int` and `dailyListeningMs: Long`. In `calculate()`, filter activity items by `today` and sum pages and listening time for daily aggregates.
- `StatsViewModel.kt` — Combine library `Flow` and settings `Flow` in `combine()` to produce reactive goal percentages. New fields in `StatsUiState`: `dailyPageGoalPercent: Float`, `dailyMinutesGoalPercent: Float`, `weeklyPageGoalPercent: Float`, `weeklyMinutesGoalPercent: Float`.
- `StatsScreen.kt` — Add "Today's Goals" row with circular progress indicators for daily pages and daily minutes. Enhance existing weekly stat cards with goal progress. New `GoalProgressCircle` composable using Canvas `drawArc`: empty ring when no goal, partial arc when in progress, filled ring + checkmark when 100%.
- `SettingsViewModel.kt` (Settings screen state) — Add 4 goal text fields. `suggestDefaults()` pre-fills based on current weekly activity (average per day). Parse and save goals on setting save.
- `SettingsScreen.kt` — Add "Reading Goals" section with 4 numeric input fields and "Suggest defaults" button.

**No New Files.**

### Key Design Decisions
- **Goals stored on `UserSettingsEntity`**, not a separate table. Single-row preferences are the established pattern. 4 scalar integers don't justify a new table + DAO + repository.
- **`0` = no goal**. UI shows "—" or invitation text, not 0%. `coerceIn(0f, 1f)` caps percentages.
- **Reactive goals**: Editing goals in Settings immediately reflects on Stats screen via shared Room `Flow`.
- **Goal achievement notifications deferred** — Visual in-app only (circular indicator fills to 100%). Push notifications are a separate feature with notification channel complexity.

### Edge Cases
| Condition | Handling |
|---|---|
| Goal set to 0 | "No goal" — hides progress arc, shows "—" |
| User changes goal mid-period | Latest saved value used immediately; percentage recalculates |
| Timezone changes | `ZoneId.systemDefault()` consistently used; daily goal uses `LocalDate.now(zoneId)` |
| Very large goal values | `coerceIn(0f, 1f)` caps percentage at 100% |
| Migration: existing users | All goal columns default to 0; first interaction prompts to set goals |
| Non-numeric input in Settings field | Defaults to previous value on save |

### Definition of Done

**Code & Data Layer**
- [ ] `UserSettingsEntity` gains `dailyPageGoal`, `dailyMinutesGoal`, `weeklyPageGoal`, `weeklyMinutesGoal` fields (all `Int`, default `0`)
- [ ] `AppDatabase` version bumped to 11 with `MIGRATION_10_11` that adds the four columns via `ALTER TABLE`
- [ ] Migration test passes: inserting/reading `UserSettingsEntity` after migration 10→11 returns correct defaults (0)

**Stats Calculation**
- [ ] `StatsSummary` includes `dailyPagesRead: Int` and `dailyListeningMs: Long`, computed correctly from activity on `today`
- [ ] `StatsViewModel` exposes `dailyPageGoalPercent`, `dailyMinutesGoalPercent`, `weeklyPageGoalPercent`, `weeklyMinutesGoalPercent` in `StatsUiState`
- [ ] Goal percentages are reactive: editing a goal in Settings immediately reflects in the Stats screen on next observation
- [ ] `StatsViewModel` computes percentages correctly: `0%` when goal is `0`, `100%` when goal is met or exceeded, correct intermediate values

**UI**
- [ ] Stats screen displays a "Today's Goals" row with circular progress indicators for daily pages and daily minutes
- [ ] The existing weekly stat cards are enhanced with goal progress indicators
- [ ] A circular progress indicator composable renders: (a) empty ring when no goal, (b) partial arc when in progress, (c) filled ring + checkmark when 100%
- [ ] The "X / Y" ratio text is visible below or beside each progress indicator
- [ ] Settings screen has a "Reading Goals" section with four numeric input fields
- [ ] Settings screen "Suggest defaults" button pre-fills goals based on current weekly activity
- [ ] Saving settings persists goals to Room and triggers reactive update on Stats screen

**Edge Cases**
- [ ] A goal value of `0` results in no indicator (shows "—" or invitation text), not 0%
- [ ] Changing a goal mid-period updates the percentage immediately without crash or stale state
- [ ] Timezone change between app restarts produces correct daily aggregates
- [ ] Fresh install (no settings row) defaults all goals to 0
- [ ] Entering non-numeric text in the Settings goal field defaults to the previous value on save

**Tests**
- [ ] `StatsCalculatorTest` has tests for `dailyPagesRead` and `dailyListeningMs` (today-only filtering)
- [ ] `StatsCalculatorTest` verifies daily + weekly aggregates do not interfere with each other
- [ ] `AppDatabaseMigrationTest` verifies migration 10→11 preserves existing data and adds goal columns with default 0

**Out of Scope**
- [ ] Push notifications for goal achievement (deferred)
- [ ] Goal streak tracking separate from activity streak (deferred)
- [ ] Goal history / timeline of past goal completions (deferred)

---

## Q1. Custom Shelves / Collections

### Current State
Library grouping is limited to automatic series-name inference via `LibrarySeriesMapper.kt`. Users cannot create named collections. Items can only belong to one implicit series grouping. No user-defined organizational structure exists.

### Architecture

**New Files:**
- `data/local/entity/CollectionEntity.kt` — Room entity: `id` (PK autoGenerate), `name` (UNIQUE index), `description`, `sortOrder`, `isDefault` (protect from rename/delete), `createdAt`.
- `data/local/entity/CollectionItemCrossRef.kt` — Many-to-many junction: composite PK on `(collectionId, libraryItemId)`, foreign keys to both tables with `CASCADE` delete, `addedAt` timestamp.
- `data/local/dao/CollectionDao.kt` — DAO with: `observeAll()`, `observeNonEmptyCollections()`, `observeCollectionsForItem(itemId)`, `observeItemsInCollection(collectionId)`, `hasItem(collectionId, itemId)`, `addItem(collectionId, itemId)` (IGNORE on conflict), `removeItem(collectionId, itemId)`, `getByName(name)`, CRUD for collections.

**Modified Files:**
- `AppDatabase.kt` — Bump version to 11. Add `CollectionEntity` and `CollectionItemCrossRef` to `@Database.entities`. `MIGRATION_10_11`: create both tables with indices, seed 4 default collections (Want to Read, Currently Reading, Finished, Favorites) with `is_default = true`, `sort_order = 0..3`.
- `AppModule.kt` — Add `provideCollectionDao()`, pass to `LibraryRepository` constructor.
- `LibraryRepository.kt` — Accept `CollectionDao` as constructor param. Expose: `observeAllCollections()`, `observeNonEmptyCollections()`, `observeCollectionsForItem(itemId)`, `observeItemsInCollection(collectionId)`, `createCollection(name)`, `renameCollection(id, name)`, `deleteCollection(id)`, `addItemToCollection(collectionId, itemId)`, `removeItemFromCollection(collectionId, itemId)`.
- `LibraryViewModel.kt` — New state fields: `collections`, `nonEmptyCollections`, `expandedCollectionId`, `showCreateCollectionDialog`, `showManageCollectionsDialog`, `collectionToRename`, `collectionToDelete`, `addToCollectionItemId`, `collectionItemsCache`. New methods: `createCollection(name)`, `renameCollection(id, name)`, `deleteCollection(id)`, `addItemToCollection(collectionId, itemId)`, `removeItemFromCollection(collectionId, itemId)`, `toggleCollectionExpanded(id)`, `showAddToCollection(itemId)`, `dismissAddToCollection()`.
- `LibraryScreen.kt` — Add "Collections" section between "Continue Reading" and "My Library". Each non-empty collection renders as horizontal scrollable shelf (collapsed) or expanded grid. Long-press context menu on library items: "Add to Collection" opens bottom sheet with collection picker + "New collection…" option. Inside expanded collection: "Remove from Collection" action. "Manage" button opens collection management dialog. Default collections show lock indicator, rename/delete disabled.

**No Changes:** `LibrarySeriesMapper.kt`, `LibraryItem.kt`, `LibraryItemEntity.kt`, `ProgressEntity.kt`, `LibraryItemDao.kt`.

### Key Design Decisions
- **Collections are orthogonal to series** — An item can be in a series AND in multiple collections. Collections render in a separate section above the main grid. Items in collections still appear in the main grid (collections are a curated filter, not a replacement).
- **4 default collections seeded on migration** — Want to Read, Currently Reading, Finished, Favorites. Empty by default (not auto-populated). `is_default` protects from UI rename/delete.
- **`ON DELETE CASCADE` on both FKs** — Deleting a collection auto-removes all junction rows. Deleting a library item removes it from all collections.
- **Composite PK prevents duplicates** — `(collectionId, libraryItemId)` + `OnConflictStrategy.IGNORE` silently ignores attempts to add an item already in a collection.

### Edge Cases
| Condition | Handling |
|---|---|
| Duplicate collection name | UNIQUE index rejects at DB level; repository checks earlier with user-friendly error |
| Adding same item twice | Silent no-op via composite PK + IGNORE |
| Deleting a collection | Items remain in library; only junction rows deleted |
| Deleting a library item | CASCADE removes it from all collections |
| Renaming a default collection | Blocked by `is_default` flag check in ViewModel |
| Empty collection | Hidden from library shelf section; visible in "Manage Collections" with "Empty" subtitle |
| Item removed from library while "Add to Collection" sheet open | DAO `addItem()` uses IGNORE; no-op, no crash |

### Definition of Done

**Data Layer**
- [ ] `CollectionEntity` exists with fields: `id`, `name`, `description`, `sort_order`, `is_default`, `created_at`
- [ ] `CollectionItemCrossRef` exists with composite PK on `(collection_id, library_item_id)` and `CASCADE` FKs
- [ ] `CollectionDao` exists with all specified methods
- [ ] `AppDatabase` version bumped to 11; `CollectionEntity` and `CollectionItemCrossRef` listed in `@Database.entities`
- [ ] `MIGRATION_10_11` creates both new tables with correct indices and seeds four default collections
- [ ] Migration test passes
- [ ] `AppModule.kt` provides `CollectionDao` and passes it to `LibraryRepository`

**Repository Layer**
- [ ] `LibraryRepository` accepts `CollectionDao` as a constructor parameter
- [ ] `LibraryRepository` exposes all collection CRUD + junction methods
- [ ] `createCollection()` rejects duplicate names with a meaningful exception

**ViewModel Layer**
- [ ] `LibraryUiState` includes all collection-related state fields
- [ ] `LibraryViewModel.init` observes `observeNonEmptyCollections()` and populates state
- [ ] `LibraryViewModel` exposes all collection actions
- [ ] Default collections are protected from rename/delete via `is_default` check

**UI Layer**
- [ ] Library screen renders "Collections" section between "Continue Reading" and "My Library"
- [ ] Each non-empty collection renders as a horizontal scrollable shelf (collapsed) or expanded grid
- [ ] "Manage" button opens the collections management screen/dialog
- [ ] Long-press on any library grid item shows context menu with "Add to Collection" and "Remove from Library"
- [ ] "Add to Collection" opens a bottom sheet listing all collections with a "New collection…" option
- [ ] "Create Collection" dialog has a text field and Create/Cancel buttons
- [ ] "Manage Collections" screen lists all collections with rename and delete actions
- [ ] Rename dialog pre-fills the existing name
- [ ] Delete collection dialog warns that items will not be deleted
- [ ] Default collections show a lock indicator and disable rename/delete
- [ ] Items inside an expanded collection have a "Remove from Collection" long-press action

**Edge Cases Verified**
- [ ] Adding the same item to the same collection twice is a silent no-op
- [ ] Deleting a library item removes it from all collections automatically
- [ ] Deleting a collection does not delete the items
- [ ] Creating a collection with a duplicate name shows an error
- [ ] All four default collections exist after a fresh install
- [ ] Default collections cannot be renamed or deleted from UI
- [ ] Collections and series groupings coexist — an item in a series can also be in one or more collections

**Testing**
- [ ] `CollectionDao` has unit tests for all query methods
- [ ] Migration test passes
- [ ] Existing `LibrarySeriesMapperTest` tests all still pass (no regression)

---

## Q3. Scraper Pagination + SyncWorker Activation

### Current State
The scraper engine only fetches a single page of results per search or sync operation. Any source with more than ~20-50 items is never fully ingested. No pagination mechanisms exist in the JSON contract or engine. `SyncWorker.schedule(context)` exists, but app startup does not currently call it, so recurring background sync is scaffolded rather than active.

### Architecture

**Modified Files:**
- `ScraperConfigContract.kt` — Add `PaginationStrategy` enum (`NONE`, `OFFSET`, `PAGE`, `CURSOR`, all `@SerialName`-annotated) and `PaginationConfig` data class: `strategy`, `paramName`, `pageSize` (default 20), `cursorPath` (nullable), `maxPages` (default 50), `maxTotalItems` (default 5000), `interRequestDelayMs` (default 500). Add `pagination: PaginationConfig? = null` to `EndpointDef`.
- `ScraperEngine.kt` — Rewrite `search()` to loop. Algorithm: parse contract → check pagination config → build initial URL → loop: fetch page → parse → extract items → dedup → check stop conditions → build next page URL. Stop conditions: empty page, exhausted cursor (null/blank), max pages reached, max total items reached. Deduplication by `[source.name, sourceId]` (first occurrence kept). Rate limiting: `delay(interRequestDelayMs)` between requests; respects `Retry-After` response header if present and longer. Error handling: page-1 failure throws `Result.failure`; page-N (N>1) failure returns partial results from pages 1..N-1 with warning log.
- `JsonScraperParser.kt` — Add pagination validation in `validate()`: `paramName` required when strategy is not `NONE`; `paramName` must match `[A-Za-z0-9_-]+`; `cursorPath` required for `CURSOR` strategy and must start with `$`; `pageSize` coerced to 1..1000; `maxPages` coerced to 1..200; `maxTotalItems` coerced to 1..50000.
- `AdapterScraperConverter.kt` — Add `AdapterPagination` data class (type, offsetParam, pageParam, cursorParam, cursorPath, pageSize, maxPages, maxTotalItems, delayMs). Map adapter pagination block to `PaginationConfig` during `convert()`.
- `ForgeAndFableApp.kt` — Call `SyncWorker.schedule(this)` from `onCreate()` after WorkManager configuration is available.
- `SyncWorker.kt` — Use paginated `ScraperEngine.search()` results unchanged; add logging that distinguishes scheduled sync from one-shot manual sync.
- `SourcesScreen.kt` / `SourcesViewModel.kt` — Add "Sync now" action if not already covered by B6 refresh; surface last sync status per provider.

**No Changes:** `ScraperConfigRepository.kt`, `ScraperRequestPolicy.kt`.

### Key Design Decisions
- **Three strategies**: OFFSET increments by pageSize; PAGE increments page number (1-indexed); CURSOR reads next-page token from response JSON and passes in next request.
- **`null` = single page**: Backward compatible. Existing configs without pagination field work unchanged.
- **No Room migration**: Pagination config lives inside the JSON blob in `ScraperConfigEntity.configJson`. No schema change.
- **Safety limits**: `maxPages` (default 50) and `maxTotalItems` (default 5000) prevent runaway pagination for misconfigured sources. Both are enforced independently — whichever triggers first stops the loop.

### Edge Cases
| Condition | Handling |
|---|---|
| Page 1 fails (HTTP error) | Returns `Result.failure` (can't return partial when nothing succeeded) |
| Page N (N>1) fails | Returns partial results from pages 1..N-1; logs warning |
| Empty page (0 items) | Normal termination; returns all accumulated items |
| Cursor is null, empty, or string "null" | Normal termination |
| Config has no pagination or strategy NONE | Single page — zero behavior change |
| Server has more pages than maxPages | Engine stops at maxPages; logs warning |
| Total items exceed maxTotalItems | Engine truncates last page's items, stops; logs warning |

### Definition of Done

**Data Model**
- [ ] `PaginationStrategy` enum exists with `NONE`, `OFFSET`, `PAGE`, `CURSOR` values, all properly `@SerialName`-annotated
- [ ] `PaginationConfig` data class exists with all fields and sensible defaults
- [ ] `EndpointDef` has `val pagination: PaginationConfig? = null` field
- [ ] All existing unit tests pass without modification

**Validation**
- [ ] `JsonScraperParser.validate()` checks: `paramName` required when strategy is not `NONE`; `cursorPath` required for `CURSOR`; `cursorPath` must start with `$`; `paramName` must match `[A-Za-z0-9_-]+`; `pageSize` coerced to 1..1000; `maxPages` coerced to 1..200; `maxTotalItems` coerced to 1..50000
- [ ] Tests exist for each validation rule (at least 6 new test cases)

**Engine Behavior**
- [ ] `ScraperEngine.search()` loops until one of: empty page, exhausted cursor, max pages, max total items
- [ ] OFFSET strategy: offset increments by `pageSize` each iteration
- [ ] PAGE strategy: page number increments (1-indexed) each iteration
- [ ] CURSOR strategy: cursor read from JSON response using `cursorPath`; passed in next request; stops when cursor is null/"null"/blank
- [ ] Deduplication: items with duplicate `[source.name, sourceId]` across pages collapsed to first occurrence
- [ ] Rate limiting: configurable `interRequestDelayMs` between requests; respects `Retry-After` header
- [ ] Error handling: page 1 failure throws; page N failure returns partial results with warning
- [ ] Safety limits enforced independently
- [ ] Existing behavior preserved when `pagination` is `null` or strategy is `NONE`

**SyncWorker Activation**
- [ ] `ForgeAndFableApp.onCreate()` schedules recurring scraper sync once with `SyncWorker.schedule(this)`.
- [ ] Existing unique work policy prevents duplicate periodic jobs across app launches.
- [ ] Active scraper configs are synced in the background on the existing six-hour cadence.
- [ ] Failed provider sync updates provider status and error message without crashing the worker.
- [ ] A manual "Sync now" action exists from Sources or refresh flow and enqueues one-shot sync.
- [ ] Sync respects network constraints or fails/retries gracefully when offline.
- [ ] Unit or integration tests verify schedule is called through a small injectable scheduler abstraction, or manual QA documents WorkManager job creation.

**Adapter Conversion**
- [ ] `AdapterScraperConverter` maps adapter pagination types and params to `PaginationConfig`
- [ ] `AdapterScraperConverter` maps `cursorPath` with `$` prefix added if missing
- [ ] `AdapterScraperConverter` returns `pagination = null` when adapter config has no pagination block

**Tests**
- [ ] At least 10 new `ScraperEngineTest` cases covering all pagination strategies, edge cases, limits, dedup, rate limiting, backward compat
- [ ] At least 5 new `JsonScraperParserTest` cases covering validation rules
- [ ] At least 2 new `ScraperConfigImporterTest` cases covering adapter pagination mapping
- [ ] All existing tests pass (no regressions)

**Non-Functional**
- [ ] No new Room migrations
- [ ] No breaking changes to `ScraperContract` serialization (new fields are optional with defaults)
- [ ] No blocking I/O on the main thread (all network + delay is inside `Dispatchers.IO`)

---

## B6. Pull-to-Refresh with Rich Empty & Error States

### Current State
No screen supports pull-to-refresh. All scrollable screens use `rememberScrollState() + verticalScroll()` instead of `LazyColumn`. Empty states are bare text (e.g., "No results found", "Book not found"). Error states have no retry buttons or illustrations. The UI feels unpolished.

### Architecture

**Prerequisite:** Bump Compose BOM from `2024.06.00` to `2024.12.00` to unlock `PullToRefreshBox` (Material3 1.3.x canonical pull-to-refresh API).

**New Files:**
- `data/connectivity/NetworkConnectivityObserver.kt` — Hilt singleton. Wraps `ConnectivityManager.NetworkCallback` to expose `val isOnline: StateFlow<Boolean>`. Emits current state on collect. Uses `callbackFlow` for lifecycle-safe callback registration.

**Modified Files:**
- `ui/components/SharedComponents.kt` — Add three shared composables:
  - `ForgeEmptyState(icon, title, subtitle, actionLabel?, onAction?)` — Centered column with large Material icon, title text, subtitle guidance, optional action button.
  - `ForgeErrorState(message, onRetry?)` — Error icon, message text, optional retry button.
  - `ForgeShimmerPlaceholder(modifier)` — Animated shimmer skeleton for initial loading states.
- `app/build.gradle.kts` — Bump BOM to `2024.12.00`.
- `LibraryViewModel.kt` — Add `isRefreshing: Boolean` and `libraryLoadError: String?` to `LibraryUiState`. Add `refresh()` method: guard against double-fire, set refreshing, reload debrid inbox, wait 400ms minimum, clear refreshing.
- `LibraryScreen.kt` — Wrap content in `PullToRefreshBox(isRefreshing, onRefresh = { viewModel.refresh() })`. Replace bare text empty states with `ForgeEmptyState`. Show shimmer during initial load. Show `ForgeErrorState` on errors.
- `DiscoverViewModel.kt` — Add `isRefreshing: Boolean` to `DiscoverUiState`. Add `refresh()` method: re-trigger top audiobooks + new releases + active search if any. 400ms minimum display.
- `DiscoverScreen.kt` — Wrap in `PullToRefreshBox`. Replace bare text with `ForgeEmptyState`/`ForgeErrorState`. Shimmer for popular/newReleases loading.
- `SourcesViewModel.kt` — Add `isRefreshing: Boolean` to `SourcesUiState`. Add `refresh()` method: re-observe configs, re-test providers in ERROR state. 400ms minimum display.
- `SourcesScreen.kt` — Wrap in `PullToRefreshBox`. Replace bare text with `ForgeEmptyState`.
- `StatsScreen.kt` — Add `IconButton` with `Refresh` icon next to "Reading Statistics" header that triggers recomputation (not pull-to-refresh — stats are purely computed local data). Empty state uses `ForgeEmptyState`.

**No Changes:** `BookDetailScreen.kt`, `SearchScreen.kt` (not in scope for pull-to-refresh).

### Key Design Decisions
- **`PullToRefreshBox` over accompanist** — First-party Material3, idiomatic Compose, no extra dependency, works with any scrollable container.
- **400ms minimum display** — Prevents flickering for fast refreshes. The `delay(400)` in each `refresh()` method gives visual feedback even when the actual work is instant.
- **Shared composables** — `ForgeEmptyState` and `ForgeErrorState` defined once, used everywhere. No duplication.
- **Connectivity-aware states** — When offline, `ForgeErrorState` shows "You appear to be offline" instead of generic error.

### Edge Cases
| Condition | Handling |
|---|---|
| Pull-to-refresh while already refreshing | `isRefreshing` guard in ViewModel; `PullToRefreshBox` natively prevents double-fire |
| Rapid refresh spam | 400ms minimum display + `isRefreshing` guard |
| Empty-after-refresh | Appropriate `ForgeEmptyState` shown (correct for truly empty collections) |
| Network error during refresh | Error surfaced in existing error state fields; `ForgeErrorState` shown with retry |
| Pull on empty content | `ForgeEmptyState` has `Modifier.fillMaxSize()` so pull gesture is detectable |

### Definition of Done

**Visual & UX**
- [ ] Pulling down from the top of **LibraryScreen** shows the Material3 circular refresh indicator and triggers data reload
- [ ] Pulling down from the top of **DiscoverScreen** shows the Material3 circular refresh indicator and triggers API re-fetch
- [ ] Pulling down from the top of **SourcesScreen** shows the Material3 circular refresh indicator and triggers provider list reload
- [ ] **StatsScreen** has a refresh icon button (not pull-to-refresh) that triggers recomputation
- [ ] Empty library shows `ForgeEmptyState` with icon, "Your library is empty", subtitle, and "Browse Discover" button
- [ ] Empty search results on Discover show `ForgeEmptyState` with search icon, "No results found", and guidance
- [ ] Empty providers on Sources show `ForgeEmptyState` with source icon, "No providers configured", and guidance
- [ ] Empty stats show `ForgeEmptyState` with bar chart icon, "No reading data yet"
- [ ] "Book not found" on detail screen shows `ForgeErrorState` with retry button
- [ ] Network errors show `ForgeErrorState` with context-specific message and retry button
- [ ] Initial loading states use shimmer placeholder skeletons instead of bare "Loading..." text
- [ ] When offline, empty/error states reflect connectivity status

**Functional**
- [ ] Pull-to-refresh while already refreshing is a no-op (no double-fire)
- [ ] Pull-to-refresh indicator respects the 400ms minimum display duration (no flicker)
- [ ] Pull-to-refresh on an empty list still shows the gesture and indicator
- [ ] `isRefreshing` state is properly reset on coroutine cancellation
- [ ] All three screen ViewModels expose `isRefreshing: Boolean` in their UI state `data class`
- [ ] `LibraryViewModel.refresh()` reloads debrid inbox and waits for DB re-emission
- [ ] `DiscoverViewModel.refresh()` re-triggers all three API calls (popular, new releases, active search)
- [ ] `SourcesViewModel.refresh()` re-tests providers in ERROR state

**Code Quality**
- [ ] `ForgeEmptyState` and `ForgeErrorState` are defined once in `SharedComponents.kt` and reused across all screens
- [ ] No duplicate empty-state or error-state composables remain
- [ ] No bare `Text("Loading...")`, `Text("No results found")`, or `Text("Book not found")` strings remain in production UI
- [ ] Compose BOM upgraded to `2024.12.00` or later
- [ ] `compileSdk` / `targetSdk` remain at 35; `minSdk` remains at 26
- [ ] No new third-party dependencies
- [ ] Lint passes
- [ ] Build succeeds

**Manual Testing**
- [ ] Pull to refresh on Library screen with items (spinner, no crash, debrid inbox reloads)
- [ ] Pull to refresh on empty Library screen (`ForgeEmptyState` remains visible)
- [ ] Pull to refresh on Discover screen (Audible APIs re-fire, popular row updates)
- [ ] Search on Discover, then pull to refresh (active search is re-queried)
- [ ] Pull to refresh on Sources screen (provider list refreshes)
- [ ] Rapid pull-to-refresh (3x quickly) — no crash, only one refresh executes
- [ ] Pull to refresh while offline — connectivity-aware state appears
- [ ] Stats screen refresh button works
- [ ] Book detail "Book not found" shows `ForgeErrorState` with retry

---

## B7. Source Trust, Ranking, and Friendly Errors

### Current State
Source results can contain noisy filenames, weak matches, unknown authors, duplicate-looking rows, and raw provider failures. Screenshots show HTTP and JSON parser errors being rendered directly to users. This makes the app feel brittle even when usable results are present.

### Architecture

**New Files:**
- `ui/screens/detail/SourceTrustMapper.kt` — Maps source result metadata into trust labels, warnings, and match confidence.
- `ui/screens/detail/SourceErrorPresenter.kt` — Converts raw exceptions/HTTP/parser messages into user-safe messages with optional technical details.

**Modified Files:**
- `BookDetailViewModel.kt` — Rank source items by confidence, file quality, file size presence, cached/debrid readiness, and title/author similarity. Group repeated provider failures into one visible warning.
- `BookDetailScreen.kt` — Show trust signals on source cards: confidence, format, size, provider, cached/waiting/downloading state, and safe warnings. Hide raw technical details behind an expandable "Details" affordance.
- `ScraperEngine.kt` — Preserve machine-readable error categories where possible: HTTP, parse, mapping, empty response, timeout, unsupported URL.
- `SourceHealthStatusMapper.kt` — Reuse friendly error mapping for provider tests.

### Key Design Decisions
- **Do not hide all errors**. Users need to know a source failed, but default copy should be actionable and non-technical.
- **Keep technical detail accessible** for debugging custom scrapers, but not as the primary visual message.
- **Confidence is advisory**. Low-confidence rows can remain visible under "More results" instead of being silently discarded.
- **Ranking is local** and deterministic; no external service is needed.

### Edge Cases
| Condition | Handling |
|---|---|
| One provider fails while another succeeds | Show results first, then compact warning |
| All providers fail | Show friendly error state with retry and source management action |
| Parser returns malformed JSON | Show "Source response could not be read" with details collapsed |
| Result has title only | Mark lower confidence but keep if downloadable |
| File size is unknown | Show "Unknown size" and rank below equivalent known-size result |
| Duplicate source rows | Collapse exact duplicates; preserve distinct formats/files |

### Definition of Done

- [ ] Raw HTTP/JSON/parser exception strings are no longer shown as primary user-facing text.
- [ ] Source errors are mapped to friendly categories: connection, authorization, timeout, invalid response, no results, unsupported URL, provider unavailable.
- [ ] Technical details remain available behind an expandable details control for custom scraper debugging.
- [ ] Source results are sorted by confidence using title/author similarity, format match, size presence, debrid readiness, and duplicate penalties.
- [ ] Low-confidence results are visually marked or grouped under "More results".
- [ ] Duplicate results from the same provider are collapsed when source identity and file metadata match.
- [ ] Source cards show at least format, media type, size when known, provider, and one trust/status label.
- [ ] If partial source search succeeds, successful results stay visible and failures are summarized below.
- [ ] If every source fails, the screen shows a retry action and a Manage Sources action.
- [ ] Unit tests cover error mapping, duplicate collapse, and source ranking.
- [ ] Manual test verifies the screenshot scenarios no longer expose raw HTTP 400 or raw JSON offset messages as primary UI.

---

## Q4. Bookmarks, Highlights, and Notes

### Current State
Reader bookmarks are tracked as a TODO, but there is no persistence model or UI. Audiobook playback has chapter/progress support, but no way to save a memorable position. EPUB/PDF rendering plans also need a place to attach bookmarks, highlights, and notes.

### Architecture

**New Files:**
- `data/local/entity/BookmarkEntity.kt` — Room entity for saved positions. Fields: `id`, `libraryItemId`, `mediaType`, `positionMs`, `chapterIndex`, `pageNumber`, `scrollFraction`, `label`, `note`, `createdAt`, `updatedAt`.
- `data/local/entity/HighlightEntity.kt` — Room entity for text highlights in EPUB/PDF. Fields: `id`, `libraryItemId`, `chapterIndex`, `pageNumber`, `selectedText`, `locator`, `color`, `note`, `createdAt`, `updatedAt`.
- `data/local/dao/BookmarkDao.kt` — DAO for observing, inserting, updating, and deleting bookmarks/highlights by library item.
- `ui/components/BookmarkSheet.kt` — Shared bottom sheet for adding/editing notes and jumping to saved positions.

**Modified Files:**
- `AppDatabase.kt` — Add bookmark/highlight entities and migration.
- `LibraryRepository.kt` — Expose bookmark/highlight CRUD and observe flows.
- `ReaderViewModel.kt` — Add bookmark current position, list bookmarks, jump to bookmark, add note, delete note.
- `ReaderScreen.kt` — Add bookmark action in reader chrome; long-press/text-selection highlight support where renderer allows it.
- `PlayerViewModel.kt` / `PlayerScreen.kt` — Add bookmark current timestamp and bookmark list/jump UI for audiobooks.
- `BackupDto.kt` / backup use cases — Include bookmarks/highlights/notes in backup export/import once B5 exists.

### Key Design Decisions
- **Bookmarks work for both readers and audiobooks**. Highlights are EPUB/PDF-only.
- **Use flexible locators**. EPUB text selection and PDF selection may need different locators; store a string locator plus normalized page/chapter fields.
- **Text highlighting V1 can be EPUB-first** if PDF text selection is not reliable with bitmap rendering.
- **Backup includes user-created notes** because losing them is worse than losing derived metadata.

### Edge Cases
| Condition | Handling |
|---|---|
| Bookmark points to missing chapter/page after file replacement | Show bookmark as unavailable; allow delete |
| Audio duration changes after re-download | Clamp `positionMs` to valid duration |
| Duplicate bookmark at same position | Update existing nearby bookmark instead of creating clutter |
| Highlight text no longer resolves | Show saved selected text and allow delete |
| User deletes library item | Cascade deletes bookmark/highlight rows |

### Definition of Done

- [ ] Room entities and DAO exist for bookmarks and highlights.
- [ ] Database migration creates bookmark/highlight tables with indices and cascade delete.
- [ ] Reader can create a bookmark at the current EPUB chapter/scroll or PDF page.
- [ ] Player can create a bookmark at the current audiobook timestamp/chapter.
- [ ] User can add, edit, and delete note text on a bookmark.
- [ ] User can open a bookmark sheet/list from Reader and Player screens.
- [ ] Tapping a bookmark jumps to the saved reader page/chapter or playback timestamp.
- [ ] EPUB text highlights can be saved with selected text and optional note.
- [ ] Bookmark/highlight data is included in backup/restore.
- [ ] Empty bookmark list has a friendly empty state.
- [ ] Unit tests cover bookmark position mapping, duplicate-near-position behavior, cascade assumptions, and backup DTO serialization.
- [ ] Manual test verifies add, edit, jump, delete for one EPUB, one PDF, and one audiobook.

---

## Database Migration Coordination

`B2a`, `Q2`, `Q1`, `Q4`, and `P2` require schema changes. Do not create multiple conflicting `10→11` migrations. Either land the selected features together in one migration or assign a sequential migration version to each feature in implementation order.

```sql
-- B2a: EPUB chapter tracking
ALTER TABLE progress ADD COLUMN chapter_index INTEGER NOT NULL DEFAULT 0;

-- Q2: Genre storage
ALTER TABLE library_items ADD COLUMN genres TEXT NOT NULL DEFAULT '';

-- P2: Reading goals
ALTER TABLE user_settings ADD COLUMN daily_page_goal INTEGER NOT NULL DEFAULT 0;
ALTER TABLE user_settings ADD COLUMN daily_minutes_goal INTEGER NOT NULL DEFAULT 0;
ALTER TABLE user_settings ADD COLUMN weekly_page_goal INTEGER NOT NULL DEFAULT 0;
ALTER TABLE user_settings ADD COLUMN weekly_minutes_goal INTEGER NOT NULL DEFAULT 0;

-- Q1: Custom shelves
CREATE TABLE IF NOT EXISTS collections (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    name TEXT NOT NULL,
    description TEXT NOT NULL DEFAULT '',
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_default INTEGER NOT NULL DEFAULT 0,
    created_at INTEGER NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS index_collections_name ON collections (name);
CREATE TABLE IF NOT EXISTS collection_items (
    collection_id INTEGER NOT NULL,
    library_item_id INTEGER NOT NULL,
    added_at INTEGER NOT NULL,
    PRIMARY KEY (collection_id, library_item_id),
    FOREIGN KEY (collection_id) REFERENCES collections(id) ON DELETE CASCADE,
    FOREIGN KEY (library_item_id) REFERENCES library_items(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS index_collection_items_collection_id ON collection_items (collection_id);
CREATE INDEX IF NOT EXISTS index_collection_items_library_item_id ON collection_items (library_item_id);

-- Seed default collections
INSERT INTO collections (name, description, sort_order, is_default, created_at)
VALUES ('Want to Read', '', 0, 1, UNIXEPOCH() * 1000);
INSERT INTO collections (name, description, sort_order, is_default, created_at)
VALUES ('Currently Reading', '', 1, 1, UNIXEPOCH() * 1000);
INSERT INTO collections (name, description, sort_order, is_default, created_at)
VALUES ('Finished', '', 2, 1, UNIXEPOCH() * 1000);
INSERT INTO collections (name, description, sort_order, is_default, created_at)
VALUES ('Favorites', '', 3, 1, UNIXEPOCH() * 1000);

-- Q4: Bookmarks and highlights
CREATE TABLE IF NOT EXISTS bookmarks (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    library_item_id INTEGER NOT NULL,
    media_type TEXT NOT NULL,
    position_ms INTEGER NOT NULL DEFAULT 0,
    chapter_index INTEGER NOT NULL DEFAULT 0,
    page_number INTEGER NOT NULL DEFAULT 0,
    scroll_fraction REAL NOT NULL DEFAULT 0,
    label TEXT NOT NULL DEFAULT '',
    note TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    FOREIGN KEY (library_item_id) REFERENCES library_items(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS index_bookmarks_library_item_id ON bookmarks (library_item_id);

CREATE TABLE IF NOT EXISTS highlights (
    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
    library_item_id INTEGER NOT NULL,
    chapter_index INTEGER NOT NULL DEFAULT 0,
    page_number INTEGER NOT NULL DEFAULT 0,
    selected_text TEXT NOT NULL,
    locator TEXT NOT NULL DEFAULT '',
    color TEXT NOT NULL DEFAULT 'yellow',
    note TEXT NOT NULL DEFAULT '',
    created_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    FOREIGN KEY (library_item_id) REFERENCES library_items(id) ON DELETE CASCADE
);
CREATE INDEX IF NOT EXISTS index_highlights_library_item_id ON highlights (library_item_id);
```

If B1 stores onboarding completion in Room, add its column to the same migration; otherwise keep onboarding state in DataStore/SharedPreferences and avoid another schema change. Every migration must have a Room migration test and preserve existing library/progress data.
