# Audiobook Product Expansion Tasks

Branch: `feature/audiobook-product-expansion`
Baseline: `fab5ec1f21678465f48812622d7a9ef0d81029d6`

Status values: Not started / In progress / Implemented / Validated / Blocked.

## Feature 1 — Home activity overview

- Product area: Home
- User problem: recent additions, recent listening, and active downloads are scattered across specialized tabs.
- Evidence: common audiobook navigation foregrounds recent/resumable activity; offline state is a strong Reddit theme.
- Reddit evidence: offline-first state appeared in 7+ independent threads.
- Why selected: high-frequency return workflow using existing real Room state.
- Current behavior: Library opens to a grid; Continue is a separate specialized tab.
- Intended behavior: a dedicated overview surfaces bounded Recently Added, Recently Played, and Active Downloads sections without fake content.
- Acceptance criteria:
  - Reachable as a normal Library tab.
  - Uses `LibraryWithProgress`/download state only.
  - Correct ordering and bounded lists.
  - Item taps open normal detail/play workflows.
  - Useful empty state; sections with no data do not pretend to have recommendations.
  - Accessible labels and progress/state text.
- Data-model/persistence: no schema change; derived from persisted `addedAt`, `lastOpenedAt`, progress, and download status.
- Domain logic: deterministic overview selection/order helper.
- UI/navigation: new Overview tab and real-data cards/rows in Library.
- Error/empty states: library load error retained; new-user overview directs to import/discover.
- Tests: ordering, caps, null recent timestamps, active status classification.
- Validation: focused JVM tests; compile/lint when JDK/SDK available; static diff check.
- Status: Implemented; static validation passed; Gradle/device validation blocked by unaccepted Android SDK licenses.

## Feature 2 — Persistent completion filter

- Product area: Library organization
- User problem: users cannot intentionally browse finished versus unfinished books.
- Evidence: Smart AudioBook Player exposes unread/in-progress/finished; organization recurs across 4+ Reddit threads.
- Why selected: existing `isFinished` becomes a visible, persistent capability rather than a hidden field.
- Current behavior: grid supports text/media filtering but no completion control.
- Intended behavior: All / In progress / Finished selector with count-aware empty states, surviving restart.
- Acceptance criteria:
  - Visible on the Library grid.
  - Filters real entries consistently, including grouped series.
  - Selection survives restart.
  - Invalid persisted values recover to All.
  - Empty filtered results explain the active filter.
- Data-model/persistence: SharedPreferences preference; no Room migration.
- Tests: filter behavior, series handling, invalid storage recovery.
- Validation: focused JVM tests and static checks.
- Status: Implemented; static validation passed; Gradle/device validation blocked by unaccepted Android SDK licenses.

## Feature 3 — Configurable rewind and forward intervals

- Product area: Playback/listening
- User problem: fixed ten-second skips do not suit different narrators, chapter density, driving, or interruption recovery.
- Evidence: Spotify documents ±15 seconds; configurable driving controls are supported by 6+ Reddit discussions and Android media guidance.
- Current behavior: full player buttons are hard-coded to ±10 seconds.
- Intended behavior: independently choose rewind and forward intervals in Settings; full-player controls dynamically display and execute them.
- Acceptance criteria:
  - Separate supported choices with safe bounds.
  - Values persist across restart.
  - Buttons invoke real `ForgePlayerManager.seekBy` offsets.
  - Dynamic content descriptions state the configured seconds.
  - Seeks remain clamped to the book timeline by the player manager.
- Persistence: focused local preference store.
- UI: Settings playback controls plus dynamic player transport controls.
- Tests: allowed-value normalization, labels, positive/negative offsets, invalid storage recovery.
- Validation: policy/unit tests and static checks.
- Status: Implemented; static validation passed; Gradle/device validation blocked by unaccepted Android SDK licenses.

## Feature 4 — Extend active sleep timer

- Product area: Playback/listening
- User problem: a listener who is still awake must reconstruct a timer instead of extending it safely.
- Evidence: trustworthy sleep timers recur in Reddit and open-source issues.
- Current behavior: Off, end-of-chapter, or replacement fixed-duration presets only.
- Intended behavior: one action adds ten minutes to an active fixed-duration timer.
- Acceptance criteria:
  - Visible only/enabled for an active fixed-duration timer.
  - Extends from the current end timestamp, not from an imprecise displayed minute.
  - Does not convert or alter end-of-chapter mode.
  - Remaining time updates immediately and remains accessible.
  - Real manager state/job drives eventual fade/pause.
- Persistence: playback-session state; no false claim of surviving process death.
- Tests: extension math, inactive/end-of-chapter no-op, overflow/bounds.
- Validation: focused JVM tests/static checks.
- Status: Implemented; static validation passed; Gradle/device validation blocked by unaccepted Android SDK licenses.

## Feature 5 — Missing-file integrity repair

- Product area: Storage/offline
- User problem: database records can claim a book is downloaded when one or more files have been moved or deleted.
- Evidence: offline/storage issues appeared in 7+ Reddit threads and recur in Voice scoped-storage issues.
- Current behavior: storage scan totals DB-marked downloads and offers deletion, but does not classify missing or partial multipart records.
- Intended behavior: scan reports missing records and a confirmed Repair action retains library metadata/progress while clearing stale local/download state. It never deletes files.
- Acceptance criteria:
  - Detects missing single files and partial multipart sets.
  - Does not mark empty/non-downloaded records as missing.
  - Shows affected titles and count.
  - Repair requires deliberate confirmation.
  - Clears stale path, part-duration/audio-part, error, and downloaded-state metadata while retaining the library row and progress.
  - Partial repair errors remain visible.
- Persistence: corrected Room state.
- Tests: complete, missing, partial multipart, empty paths, deterministic reset.
- Validation: focused JVM/DAO tests where supported; static checks.
- Status: Implemented; static validation passed; Gradle/device validation blocked by unaccepted Android SDK licenses.

## Feature 6 — Persistent private search history and suggestions

- Product area: Search/discovery
- User problem: repeated local-library queries must be retyped and there is no privacy control because there is no history at all.
- Evidence: prominent search and organization are recurring needs; Android search guidance supports recent-query controls.
- Current behavior: local search only shows live results for the current query.
- Intended behavior: bounded most-recent-first query history appears when blank; tap to rerun; remove one or clear all.
- Acceptance criteria:
  - Commit only a meaningful explicit query/action, not every keystroke.
  - Trim/normalize, deduplicate, and bound entries.
  - Persist across restart.
  - Tap reruns search; remove one and clear-all work immediately.
  - Empty state explains local-library search scope.
  - Accessible action labels.
  - Corrupt/invalid persisted data recovers safely.
- Persistence: focused SharedPreferences store.
- Tests: normalization, dedupe, bound, ordering, remove, clear, corrupt recovery.
- Validation: focused JVM tests/static checks.
- Status: Implemented; static validation passed; Gradle/device validation blocked by unaccepted Android SDK licenses.

## Deferred high-value work

- Complete Android Auto playable media resolution.
- Process-death player restoration and service-owned progress tracking.
- Bounded playback-position recovery history.
- Unify all downloads behind WorkManager.
- Separate imported and managed-download storage roots with migration.
- Backup v2 for collections, chapters, and listening sessions.
- Real Room migration instrumentation tests.
- Narrator/edition modeling and dedicated author/narrator pages.
