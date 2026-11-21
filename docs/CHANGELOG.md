# Changelog

Newest first. Play uploads are manual signed AABs with no git tags, so each release section names the main commit range it covers. Play-ready notes for the next upload are in [release/play-release-notes.md](../release/play-release-notes.md).

# Next Play upload — versionCode 7 or higher (proposed versionName `0.2.0`, not decided)

Covers main from `b61d0eb` (12 Nov 2026, closed test live) to `371ef2d` (#160, 21 Nov 2026). Before uploading, see the open release questions in the Play notes, mainly the versionCode floor, which What's new block to use, and an in-place upgrade check from a v6/v7 build. Build from `main` or a branch that contains `MIGRATION_29_30`.

## Reader
- EPUB books with missing or unusable resources show an error instead of crashing. That error now suggests re-importing or re-downloading the book (#150).
- DRM-free EPUBs with obfuscated (embedded) fonts open instead of reporting DRM (#154).
- Read Aloud no longer marks a book finished when text-to-speech fails or no voice is installed (#154).
- PDFs follow night mode, with a page slider, Go to page and the document outline (#154).
- Loading, error and placeholder states follow the selected page theme, so they stay readable on Light and Sepia (#149).

## Player
- Streamed audiobooks get chapters when the provider or container exposes them, and the chapters are kept for later sessions. Multipart streams without a timeline mapping keep chapters off (#151).

## Library and backup
- Testers on the versionCode 6 closed-test build can update without a crash at launch. Room schema 30 reconciles that build's schema 29 (`stream_prepare_*` columns) with main's schema 29 (indexes), and a restore keeps a book's migrated stream-preparation state (#160).
- Your library records travel to a new phone through Android's device backup, and a fresh install offers to restore them. The snapshot is the sanitized backup: no database, credentials, signed URLs, paths or book files (#155).
- Library search stops at 200 results. Room schema 28→29 adds indexes for library order and download-state queries (#156).
- Playback progress no longer re-sorts the library every tick. Per-second playback state no longer recomposes the whole app, and grid/tab work is cheaper (#153).

## Release build
- Release builds need explicit `-PversionCode`/`-PversionName`, refuse a code at or below `release/shipped-version-code.txt`, and refuse unsigned upload artifacts. Unused billing scaffolding and the `BILLING` permission are removed (#152).

# On main 5 Sep – 12 Nov 2026 (no Play upload from main confirmed)

These merged to main after the versionCode 4 build. The v6 upload came from a separate branch (`c1ce0a8` lineage), so testers on that build will see these features for the first time in the next main-based upload.

- **Reader:** page themes, margins and line spacing (#86); highlights with notes and Markdown export (#87); contents and in-book search (#88); Read Aloud for EPUB and MOBI (#89); DRM-free AZW3 (#91); tap-to-hide controls and edge/volume-key page turns (#96, #121); faster PDF paging (#106).
- **Player:** volume boost (#93); Up next continues to the next book (#109, #115, #117, #132); Skip silence (#123); resume from headphones or the media card after the app is killed (#122, #126, #127); home-screen widget (#125); automatic bedtime sleep timer (#134); spoken-word equalizer (#136, #141).
- **Library, import and storage:** "Open with" and "Share to" import (#94); EPUB title, author and cover from the book's own metadata (#107, #118); remove a download but keep the book (#108, #111, #113); storage totals include imports (#105, #114, #133); adaptive library grid and rail (#100).
- **Sources and Discover:** title-only custom source search with author and trust ranking (#82, #84); EPUB preferred over AZW3/MOBI (#90); one card per debrid provider (#98); offline banner and Retry (#99, #104); OPDS catalogues (#128, #131, #137, #140, #143).
- **Fixes and hardening:** download/streaming progress and recovery (`2ad7e40`); notifications requested when first needed (#120); light-theme status bar and mini-player contrast (#95, #139); navigation and detail fixes (#92, #97, #101, #110, #112, #116, #119, #124, #130, #138, #142); redacted error logging and token caching (#146); Play Billing added (#72) and later removed (#152).

# Earlier — July–August 2026 (merged before the versionCode 4 build)

These sections were the stale "Unreleased" stack; all landed on main by 17 Aug 2026.

## download queue pause and resume

### Added

- Pause and resume for the debrid download queue, including Home controls and notification actions. Pause is a durable hold: it does not set the cancellation marker, keeps completed multipart parts, and is not picked up by batch recovery. Cancel still wins if both markers are present.

### Validation

- Unit tests cover pause/resume policy (`DownloadQueueControlPolicyTest`) plus display, recovery, and primary-action coverage.

---

## structured source quality

### Added

- Scraper `qualityScore` / `qualityTier` mappings are kept as structured search-hit data, not only mixed into the description blob. They stay off Room and backups: a saved library row does not pretend it still knows the provider score.
- Source ranking, duplicate collapsing, the recommended-source summary, and source-card detail lines use that signal when a provider actually supplied it. Title match still outranks quality.

### Validation

- New unit tests for parse/rank/display (`SourceQualityTest`) plus coverage in `SourceTrustMapperTest`, `SourceResultDeduperTest`, `SourceRecommendationPolicyTest`, and `ScraperEngineTest`.

---

## per-provider search loading

### Changed

- Book detail and Discover search now fill in one provider at a time. Slow scrapers no longer hide already-finished results, and the status line names the providers still running.

### Validation

- Unit tests cover incremental source rows, catalogue slots, and cancellation-safe result handling (`SourceSearchProgressTest`, `CatalogSearchProgressTest`, `CancellableSearchResultTest`).

---

## provider outage support guide

### Added

- `docs/provider-outages.md` is the support/incident playbook for TorBox, Real-Debrid, catalogue, scraper, and Kindle failures. The app still has no status backend: local library and already-downloaded files stay available, downloads retry transient 5xx/429 errors a bounded number of times, and 401/403 stay credential problems.

### Validation

- Unit tests lock the user-facing outage vs authorization vs rate-limit copy (`SourceErrorPresenterTest`, `AudiobookStreamFailureMessagesTest`).
- `testDebugUnitTest` (824 tests) and `lintDebug` pass on JDK 17.

---

## settled sources on book detail

### Changed

- Opening a book that has already settled on a source no longer searches the scraper providers. A downloaded copy, or a stream previously started from a chosen source (the debrid transfer ids persisted on the row), is the answer that search would produce, so the detail screen opens straight onto it. The Sources section says why it was skipped and offers **Find Other Sources**, which runs the full search on demand.
- A failed download is deliberately not treated as settled, so the alternatives come back automatically when a transfer breaks.
- Play on a settled book goes through the playback coordinator with no ranked candidate list, which still prefers a local copy and falls back to the row's own stream handle.

### Validation

- New unit tests for the skip decision (`SettledSourcePolicyTest`), alongside the existing `DetailPrimaryActionPolicyTest` and `BookDetailLocalMediaTest`.
- `testDebugUnitTest` passes on JDK 17.

---

## source management polish

### Added

- Undo for deleting a custom scraper definition: deleting a source hides it immediately with a 5-second **Undo** action, but the Room row and its Keystore-backed credential are only actually removed once that window elapses without an undo. Starting a new deletion while one is still pending commits the earlier one right away.

### Validation

- New unit tests for the visibility-filtering logic (`PendingScraperDeletionTest`).
- `testDebugUnitTest`, `assembleDebug`, and `lintDebug` all pass on JDK 17 / Android SDK 36.

---

## UI / UX redesign

### Changed

- Bottom navigation is now **Home | Library | Discover | Sources**, with clear screen purposes.
- **Home** shows activity only: dense Recently Played rows, Recently Added, Active Downloads.
- **Library** focuses on Browse / Reading / Shelves / Inbox (no overlapping “Home” tab).
- Listening **Stats** moves under Settings → Listening stats (still available via `stats` route).
- Softened selected-tab chrome (primary hairline instead of gold pill/border).
- Missing covers use monogram fallback plates; dense rows show monogram only.
- Mini-player remains visible for titled/loaded sessions and is slimmed above bottom nav.
- Discover spacing and section hierarchy tightened; screen titles replace brand repetition.

### Fixed

- `coverMonogram` no longer crashes on symbol-only titles.
- Fallback cover plates are size-adaptive (no clipping in dense rows).
- `LibraryTab` saved state restores safely across upgrades.
- Recently Played / mini-player controls meet 48dp touch-target floor.

### Validation

- Unit tests, `assembleDebug`, and `lintDebug` pass on JDK 17.
- Native emulator screenshots unavailable in this cloud environment (no `/dev/kvm`).

---

## audiobook stability and acquisition UX

### Added

- Recommendation-first source selection on book details, including confidence and match reasons.
- An explicit **Choose another version** path that preserves advanced access to provider results.
- Startup recovery for interrupted debrid downloads and stale hidden temporary files.
- Ownership-scoped cleanup of app-managed single and multi-part files when a book is removed; imported files outside app storage remain untouched.
- Resumable multi-file audiobooks: every completed part is persisted and reused after a failure, retry, or app restart.
- Credential-safe debug HTTP logging for provider tokens in query strings and authorization headers.
- Media-type-safe provider selection so audiobook requests cannot silently become PDF/ebook downloads.
- Focused tests for recommendation ranking, low-confidence behavior, validated connectivity, safe filenames, collision handling, transfer commit, empty responses, and failure cleanup.

### Changed

- Downloads now stream into a unique hidden `.part` file and commit only after a non-empty transfer completes.
- Existing completed filenames are preserved; a subsequent file receives a numeric suffix.
- Multipart retries validate and skip already completed app-managed parts, then resolve fresh provider URLs only for missing parts.
- Automatic downloads require Android-validated internet connectivity, avoiding captive portals and unverified networks.

### Fixed

- Interrupted or cancelled transfers no longer leave a partial file that can be mistaken for a playable download.
- Empty HTTP responses can no longer be marked `DOWNLOADED`.
- Cold-start cleanup no longer risks deleting an active transfer in the new process.
- Removing a downloaded book no longer leaves its app-managed audio files orphaned.
- Book details no longer lead with every raw scraper result when a sufficiently confident recommendation exists.
- A late failure in a multi-file audiobook no longer discards all chapters downloaded earlier in the transfer.
- The generic “source could not be reached” condition is treated as transient and handed to automatic background retry.
- Mixed downloads can keep supplemental PDFs available while selecting only playable audio parts for an audiobook.
- Illustrated/image-heavy PDFs now trim only provable white scan margins, preserve full-bleed pages, bound zoom/pan, and offer double-tap zoom plus a visible **Fit page** reset.

No database migration or user setup change is required.

---

## Change notes — `feature/ui-ux-batch-1`

Merged into `main` on 2026-07-08 as a fast-forward of 18 commits.
Branch: `feature/ui-ux-batch-1` → `main`.
Files changed: 11. Total diff: +1604 / -351.

This was a multi-batch UI/UX pass driven by user feedback on the
Library page ("too cluttered", missing bulk actions, broken affordances)
and the Stats page ("plurals wrong", "looks off when populated"). It
also adds bulk "Save to device" file export.

---

### What's new for users

#### Library page — completely restructured

The Library page used to have four sections stacked on a single scrolling
canvas (Continue Reading, Custom Shelves, My Library grid, Debrid Inbox).
It felt like a table of contents rather than a usable page. Now it's a
**4-tab segmented control** with one purpose per tab:

| Tab | Shows |
|---|---|
| **Library** *(default)* | Search bar + cover grid only. No other sections. |
| **Reading** | Continue Reading rows. |
| **Shelves** | Custom collection rows. |
| **Inbox** | Debrid Inbox card with full-screen real estate. |

Each tab carries a count badge ("Reading 1", "Shelves 5", "Inbox 13") so
the user sees activity at a glance. Tab selection persists across app
restarts. The Inbox badge is muted grey (was previously gold, removed
because the count was shouting for no reason).

#### Library page — collection shelves made compact

Previously: expanded collection shelves rendered **every book** in a
3-column grid, eating the entire viewport. Collapsed shelves showed
covers at 104dp wide **plus** a duplicate title text underneath.

Now:
- Collapsed shelves show **60dp thumbnails only** (no badges, no duplicate
  titles).
- Expanded shelves cap at **6 items** with a "+ N more" footer.
- Shelf rows are single-line: just the collection name and a chevron.

#### Library page — bulk action toolbar wired up

The selection toolbar (long-press a cover) now exposes **four** actions:

1. **Add to collection** (gold bookmark)
2. **Save to device** (gold share icon — *new*)
3. **Remove from library** (red trash)
4. **Export to Kindle** (gold phone-with-arrow)

Previously only Export to Kindle was wired. "Add to collection" and
"Remove from library" both routed to the existing dialogs / sheet —
which had been sitting unused. Bulk operations are now functional.

#### Library page — new "Save to device" export

A new bulk action that opens the system file picker (SAF OpenDocumentTree).
User picks a destination folder (Documents, Audiobooks, ReadEra's folder,
SD card, anywhere) and each selected file is copied there with its title
and format extension as the filename (e.g. `Project Hail Mary.epub`,
`Mistborn.m4b`).

No permissions required. Works on any Android version. Use case: copy
library books into another reader app's folder for cross-app workflows.

#### Library page — empty-state CTA fix

The "Collections" empty-state CTA was incorrectly showing when the user
had collections defined but no items in them yet. Now it only shows
when zero collections exist; passive hint text shows when collections
exist but are empty.

#### Stats page — populated-state redesign

The Stats page had a working empty-state hero card but the populated
state looked like an afterthought: bookmark icon decoration, "1 Days"
plural bug, no visual hierarchy, goals showing "—".

Now:
- Streak is the visual centerpiece (big number with "DAY"/"DAYS" plural).
- Time listened and pages read inlined next to streak as secondary stats.
- Goals demoted to a compact horizontal progress bar panel.
- Bookmark icon decoration removed.
- Plural fixed (`1 Day`, `2 Days`).

#### Cover badge grammar — standardised

Every cover in the library grid now follows the same badge layout:
- **TL** = source pill (where the file came from)
- **TR** = format icon (audiobook / ebook)
- **BL** = series chip (only when item is in a series)
- **BR** = download state

This replaced ad-hoc badges that were inconsistent across screens.

#### Title truncation — fixed

Previously, long titles (e.g. "He Who Fights with Monsters: A LitRPG
Saga") would truncate with ellipsis under each cover. The fix dropped
the redundant title line and let the cover art carry the title. Underneath
each cover is now: **author (bold) · duration · format chip**.

The title is still fully readable — it's on the cover. If you want to
read it again, you tap the cover and the book detail page shows it large.

#### Navigation polish

- Bottom nav now respects the `navigationBars` inset (was previously
  clipped on devices with software navigation).
- Active tab in the bottom nav gets a gold border ring around its icon
  (was just text-color change before).
- "Source pills" on book covers show origin (Custom / Audible / Open
  Library etc.) consistently across the app.

---

### What's new for developers

#### Tech debt resolved

- **Kotlin 2.0.21 migration** — bumped from 1.9.x. K2 compiler enabled.
- **AGP 8.7.3** — bumped from 8.5.x.
- **Compose BOM 2025.09.00** — bumped to latest stable.

#### Architecture

- `LibrarySelectionState` was already there for multi-select; the UI
  finally wires all bulk operations to it.
- `LibraryUiState.pendingBulkDelete` and `pendingDeviceExport` are
  new state fields for the bulk-confirmation and SAF-picker flows.
- `BulkActionsToolbar` is the single source of truth for selection
  actions — composable, easily extendable.
- `LibrarySegmentedTabs` is a new private composable in
  `LibraryScreen.kt` (line ~2330+) — reusable for any future
  segmented-tab UI.

#### Testing

- All existing unit + integration tests still pass.
- Manual verification on Pixel 9 (Android 15) at every batch boundary.

---

### Migration notes

No breaking API changes for users. No data migrations needed. Existing
collections, library items, progress data all carry over unchanged.

The `LibraryScreen` composable signature is unchanged. Internal
implementation is split across more private composables.

---

### Commits in this branch

```
8045959 feat: bulk 'Save to device' export via SAF folder picker
d5bc662 fix(ui): drop Inbox card gold border + count pill — redundant with tab
3564ecd fix(ui): drop Inbox tab gold highlight — same styling as other tabs
27a56cb fix(ui): Batch 8 — drop 'All' tab, default to dedicated grid view
d1c62d6 feat(ui): Batch 7 — Library page 4-tab segmented control (Concept B)
cca68dd fix(ui): declutter Library page — drop redundant headlines and subtitles
a4c3d26 fix(ui): compact collection shelves — collapsed thumbnails, title fix, cap at 6
67dccde fix(ui): wire missing bulk-toolbar actions (Add to collection, Remove from library)
33619d0 fix(ui): regression — Collections CTA was hiding existing collections
5dc922c feat(ui-ux): Batch 4 — Stats populated-state redesign + quick fixes
50b2e9d feat(ui-ux): Batch 3 cycle 2 — Stats hero + scrubber skip-window markers
e64a2dd feat(ui-ux): Batch 3 — Collections CTA, cover badge grammar, title truncation
b49ab98 fix(ui): respect navigationBars inset on bottom nav
1504133 feat(ui-ux): K2 migration + gold active-tab border
897d496 feat(ui-ux): Batch 2 polish — hide disabled debrid cards, explicit search filter, gold chapter pill
b8e4943 fix(ui-ux): address PR #3 review findings
6a89048 feat(ui-ux): Batch 2 polish — source badges, inbox prominence, 2-line titles, gold-bordered tab
51f43b6 feat(ui-ux): Batch 1 polish — consistent active tab, skip duration labels, Notes empty-state CTA
```

The earliest commit on this branch (`51f43b6`, Batch 1) is the merge
base. Branches older than Batch 1 in the main history are unrelated.
