# Forge & Fable current project map

This is the authoritative quick orientation for the current application. Read it before older audits or broad design notes. `docs/archive/ARCHITECTURE.md`, `docs/archive/CODEX_AUDIT.md`, and `docs/archive/new_features.md` contain historical context and may describe superseded designs.

## Build and entry points

- Android application id: `com.forgeandfable`.
- Kotlin/Compose app using Room, Hilt, Retrofit/OkHttp, Media3, WorkManager, and AndroidX Security Crypto.
- Application startup: `app/src/main/java/com/forgeandfable/ForgeAndFableApp.kt`.
- Compose host/navigation: `MainActivity.kt`, `ui/navigation/AppNavigation.kt`.
- Build prerequisites and exact commands: `BUILD.md`.
- Merge gate: `scripts/local-check.sh`, run locally by Devin with results reported on the PR. GitHub Actions (`.github/workflows/build.yml`, `semgrep.yml`) are manual-only; GitHub does not enforce the gate.
- Play Billing: `di/PlayBillingModule.kt` builds a `BillingClient` with Play Billing Library 9.1.0 so release manifests merge `com.android.vending.BILLING`. The client is not connected and does not query products or launch purchases.

## Database and local state

- Database: `data/local/AppDatabase.kt`, file `forge_and_fable.db`, schema version **30**.
- Explicit migrations run from `1→2` through `29→30`; there is no destructive fallback.
- `AppDatabase.VERSION` must track the `@Database` version: it stamps exported backups and gates imports.
- `23→24` adds global `audiobookDeliveryPreference` (default `STREAM_FIRST`) and per-book `audiobookDeliveryOverride` (default `NULL`).
- `25→26` rebuilds `library_items` so upgraded and fresh databases agree on column defaults.
- `26→27` adds `library_items.release_date`, a user-editable publication date held as a partial ISO-8601 string (`YYYY`, `YYYY-MM`, or `YYYY-MM-DD`). Columns added by a bare `ALTER TABLE` must not declare a `defaultValue` on the entity, because SQLite does not record one in `PRAGMA table_info`.
- `27→28` adds `library_items.edition_group_id` (indexed) and `progress.mirrored_from_item_id`, which link editions of the same work and mark a position mirrored from the other edition. Added by bare `ALTER TABLE`, so neither declares a `defaultValue` on the entity.
- `28→29` adds three `library_items` indexes — `added_at`, `(last_opened_at, added_at)` and `(download_status, added_at)` — so library ordering and download-state reads use an index instead of a temporary b-tree sort.
- `29→30` reconciles two different version-29 databases. The versionCode 6 Play build (`release/0.1.0-alpha-v7`, from `c1ce0a8`) shipped a 28→29 that added nullable `library_items.stream_prepare_*` columns and no indexes. Version 30 carries both the indexes and those columns (unused on main for now), and the migration checks `PRAGMA table_info` and adds only what is missing.
- Library search is a case-insensitive substring match over title, author and file path. A leading `%` cannot use an index, so the query is bounded instead: it applies the open media-type tab and finished filter in SQL, reads newest-first through the `added_at` index and stops at `LibraryRepository.LIBRARY_SEARCH_RESULT_LIMIT` (200). Keystroke debounce is `LibrarySearchTiming.DEBOUNCE_MS` (120 ms), shared by the library and search screens. Measured by `app/src/test/.../LibrarySearchQueryCostTest.kt`.
- Exported schemas are in `app/schemas/com.forgeandfable.data.local.AppDatabase/`.
- Core entities include library items, progress, chapters, collections, bookmarks/highlights, listening sessions/history, scraper configs, user settings, playback-speed overrides, and bulk export jobs.
- DAOs are in `data/local/dao/`; repositories and use cases enforce write boundaries.

## Playback

- Orchestration: `domain/player/AudiobookPlaybackCoordinator.kt`.
- Local/remote resolution: `DefaultAudiobookStreamResolver.kt`, `AudiobookStreamResolver.kt`, `RemoteAudioUrlPolicy.kt`.
- Media3 service/player: `PlaybackService.kt`, `ForgePlayerManager.kt`, `PlaybackProgressTracker.kt`.
- `PlaybackPhase.kt` exposes buffering, audio-focus wait, reconnecting, and terminal failures to the full player and mini-player; failed recovery offers retry and book/source navigation.
- Android Auto / Automotive: the application declares `com.google.android.gms.car.application` → `@xml/automotive_app_desc`. `CarMediaSessionCallback` uses `CarMediaControllerPolicy` to accept trusted controllers, Android Auto / Automotive media hosts, and debug Media Controller Test packages. DHU/MCT testing steps are in `BUILD.md`.
- Read aloud (EPUB/MOBI): `domain/readaloud/`. `ReadAloudController` synthesises sentences with the device TextToSpeech engine to private cache files and plays them in-process, so media buttons route to the app. While it runs, `PlaybackService` swaps its `ReadAloudPlayer` (a `SimpleBasePlayer`) into the media session in place of ExoPlayer. Starting it pauses an audiobook, and an audiobook playing stops it. Progress is saved as an ebook chapter/fraction, never audiobook milliseconds. Voice and speed live in the `read_aloud_preferences` SharedPreferences store.
- `STREAM_FIRST`/`DOWNLOAD_FIRST` selection and per-book overrides are resolved by `AudiobookDeliveryPreferenceResolver.kt` and `AudiobookDeliveryPlan.kt`.
- Remote playback requires HTTPS. Debug-only local development HTTP is limited to loopback/emulator hosts; local filesystem playback does not use this policy.
- Provider refresh descriptors store durable TorBox/Real-Debrid identities and file IDs, never signed resolved URLs.

## Sources and imports

- Catalogue integrations: `AudibleRepository`, `OpenLibraryRepository`, and `GoogleBooksRepository`.
- Custom source contract/parser/import: `domain/scraper/ScraperConfigContract.kt`, `JsonScraperParser.kt`, `ScraperConfigImporter.kt`, `AdapterScraperConverter.kt`.
- Runtime requests/mapping: `ScraperEngine.kt`.
- Source persistence/UI: `ScraperConfigRepository.kt`, `ui/screens/sources/`.
- Persisted scraper configs contain non-sensitive definitions plus opaque secret references. API-key, bearer, and basic credentials are stored in the Android Keystore-backed `EncryptedScraperSecretStore`; legacy inline credentials are migrated at startup or fail closed for re-entry.
- Local file import: `data/import/`, with managed files under `filesDir/imports/`.
- "Open with" and "Share to Forge & Fable": `MainActivity` (singleTask) has VIEW/SEND/SEND_MULTIPLE filters for the supported book and audio types. `SharedFileIntent` turns the intent into content/file URIs (never http(s); file paths inside the app's data are refused), and `SharedFileImporter` copies them at once through `ImportLocalFilesUseCase` while the sender's temporary grant is held, with no persistable permission, then opens the book (or Library for several).
- Manual metadata editing: `ui/screens/detail/MetadataEditForm.kt` and the editor dialog in `BookDetailScreen.kt` cover title, author, narrator, language, edition, release date, description, series, and artwork. `domain/metadata/ReleaseDateFormat.kt` parses and displays partial publication dates; `domain/metadata/ArtworkCandidates.kt` builds the cover picker's options from the item and the provider search already running on the detail screen.
- Cover artwork picked from the device is copied by `data/storage/ArtworkStore.kt` into `filesDir/artwork/` and referenced as a `file://` URL, because the picker's grant is one-shot. That directory is deliberately outside the FileProvider boundary — nothing shares artwork outward.
- EPUB/PDF/MOBI readers: `domain/epub/`, `domain/pdf/`, `domain/mobi/`, and `ui/screens/reader/`.
- Kindle files go through `Mobi6Parser`. AZW3 (KF8), and the KF8 half of a joint `.mobi` (EXTH 121), are rebuilt by `Kf8Reader` from the skeleton/fragment indexes into XHTML parts, with images extracted to the session directory and the NCX as contents. MOBI6-only files keep the original path. DRM-flagged files fail with a clear message; nothing decrypts. HuffDic compression is reported as unsupported. Test fixtures and their generator are in `app/src/test/resources/mobi/`.
- Reader page style (theme, margins, line spacing) persists in the `reader_preferences` SharedPreferences store (`ReaderThemePreferences`), not Room.
- Reflowable pages run only the reader's own script (`ui/components/EpubReaderScript.kt`), admitted by a per-WebView CSP nonce; book scripts are stripped by `sanitizeEpubHtml` and blocked by the CSP, and the JS bridge accepts only a highlight id. Selection highlights store `epub:v1;chapter=…;start=…;end=…` body-text offsets (`domain/reader/HighlightLocator.kt`) in the existing `highlights.locator` column; older typed-in highlights are found by their text. `HighlightMarkdownExporter` builds the share/save export locally.

## Debrid and download architecture

- Provider APIs/mapping: `TorBoxRepository.kt`, `RealDebridRepository.kt`, `data/remote/`.
- Durable identities: provider IDs and `TorBoxSourceIdentity`/`RealDebridSourceIdentity` metadata. Provider-resolved URLs are response data only.
- Download worker: `domain/download/DebridDownloadRetryWorker.kt` with `DebridDownloadLocks`, cancellation markers, pause/resume via `DownloadQueueController`, bounded retry, foreground promotion policy, and startup recovery. Paused rows are skipped by batch recovery; cancel still persists its marker before WorkManager is asked to stop.
- `DownloadAttemptRunner` gives item-specific and batch work the same post-transfer retry decision. `DownloadStatusPresenter` supplies safe status copy; `DownloadActivityStore` shares transient byte/speed measurements with the app. Unknown-length responses retain actual bytes, and multipart progress uses byte totals rather than equal part weighting.
- Home retains failed queue items and links to `DownloadsScreen`; book details share status and live activity. Download outcome notifications open the affected book, while the summary opens Downloads.
- Storage/download safety: `data/download/AppStorageDownloader.kt`, `data/storage/ManagedStorageRoots.kt`, `DownloadRecordIntegrity.kt`, and `MultipartDownloadResumePolicy.kt`.
- App-managed downloads are under `filesDir/downloads/`; transfers use temporary files and collision-safe finalisation. Multipart records retain file identity/local progress, not provider download URLs.
- File sharing is limited by `res/xml/file_provider_paths.xml` to `filesDir/downloads/` and `filesDir/imports/`; the provider is not exported.

## Backup and privacy boundaries

- Export/import: `data/backup/BackupExportUseCase.kt` and `BackupImportUseCase.kt`.
- `BackupSanitizer` is applied at both export and import boundaries. Backups omit local filesystem paths, `file://` cover URLs for device-picked artwork, provider remote URLs, multipart `downloadUrl` values, debrid credentials, and scraper secrets. Authenticated scraper definitions restore as requiring credential re-entry.
- Debrid credentials: `data/remote/auth/EncryptedTokenProvider.kt`.
- Scraper credentials: `data/remote/auth/EncryptedScraperSecretStore.kt`.
- Android backup/device-transfer rules exclude both encrypted stores, databases, downloads, imported files, cover art, and backup files. The Room database cannot travel: its rows hold local paths, provider URLs and scraper definitions.
- The library crosses a device change as the sanitized snapshot in `data/backup/LibrarySnapshotFiles.kt` (`filesDir/library-snapshot/`). `AutoBackupUseCase` rewrites it on start and on library changes, gated by `AutoBackupPolicy` (15-minute floor, never from an empty library); Android carries it in cloud backup and device transfer because no rule excludes it, and `BackupRulesTest` fails if one starts to. On an empty shelf `RestoreOfferPolicy` decides whether `LibraryBackupCard` offers the restore.
- Current data handling is documented in `docs/privacy-policy.md`.
- Third-party outage triage is documented in `docs/provider-outages.md`. The app has no status backend; local library and already-downloaded files stay available.

## Testing

- Unit tests: `app/src/test/`.
- Instrumentation tests: `app/src/androidTest/`, especially `AppDatabaseMigrationTest.kt` for v20→latest, v23→v24, v24→v25, v25→v26, v26→v27, and v27→v28.
- Reader flows: `ui/screens/reader/ReaderFlowsInstrumentedTest.kt` drives the real `ReaderScreen` and `ReaderViewModel` on a device with generated EPUB and PDF files: paging, resume, bookmarks, contents, search, text size and the missing/damaged-file errors.
- PRs merge on the local check run by Devin, with results reported on the PR: full unit tests, lint, debug build, unsigned release lint/build/R8/AAB, and Room migration, car artwork and reader-flow instrumentation on a running API 35+ emulator/device. OSV and Gitleaks run when installed locally. Skipping unavailable-device instrumentation is explicitly a partial check, not a full gate pass.

## GitHub/release status

- GitHub Actions are manual-only while Actions spending is unavailable. Push-to-main dated debug alpha releases no longer run automatically; the retained push-only release job also skips manual dispatch. Release APKs are currently unsigned.
- Do not treat open draft website/dev-environment PRs or historical markdown roadmaps as current architecture. Review their diffs against `main` before deciding whether they are obsolete or contain unique work.
