# Forge & Fable current project map

This is the authoritative quick orientation for the current application. Read it before older audits or broad design notes. `ARCHITECTURE.md`, `CODEX_AUDIT.md`, and `new_features.md` contain historical context and may describe superseded designs.

## Build and entry points

- Android application id: `com.forgeandfable`.
- Kotlin/Compose app using Room, Hilt, Retrofit/OkHttp, Media3, WorkManager, and AndroidX Security Crypto.
- Application startup: `app/src/main/java/com/forgeandfable/ForgeAndFableApp.kt`.
- Compose host/navigation: `MainActivity.kt`, `ui/navigation/AppNavigation.kt`.
- Build prerequisites and exact commands: `BUILD.md`.
- CI workflow: `.github/workflows/build.yml`.
- Play Billing: `di/PlayBillingModule.kt` builds a `BillingClient` with Play Billing Library 9.1.0 so release manifests merge `com.android.vending.BILLING`. The client is not connected and does not query products or launch purchases.

## Database and local state

- Database: `data/local/AppDatabase.kt`, file `forge_and_fable.db`, schema version **29**.
- Explicit migrations run from `1→2` through `28→29`; there is no destructive fallback.
- `AppDatabase.VERSION` must track the `@Database` version: it stamps exported backups and gates imports.
- `23→24` adds global `audiobookDeliveryPreference` (default `STREAM_FIRST`) and per-book `audiobookDeliveryOverride` (default `NULL`).
- `25→26` rebuilds `library_items` so upgraded and fresh databases agree on column defaults.
- `26→27` adds `library_items.release_date`, a user-editable publication date held as a partial ISO-8601 string (`YYYY`, `YYYY-MM`, or `YYYY-MM-DD`). Columns added by a bare `ALTER TABLE` must not declare a `defaultValue` on the entity, because SQLite does not record one in `PRAGMA table_info`.
- `27→28` adds `library_items.edition_group_id` (indexed) and `progress.mirrored_from_item_id`, which link editions of the same work and mark a position mirrored from the other edition. Added by bare `ALTER TABLE`, so neither declares a `defaultValue` on the entity.
- `28→29` adds nullable `stream_prepare_torrent_id`, `stream_prepare_provider`, and `stream_prepare_started_at` columns to `library_items` for durable background stream preparation. No schema change is required for the source/performance implementation.
- Exported schemas are in `app/schemas/com.forgeandfable.data.local.AppDatabase/`.
- Core entities include library items, progress, chapters, collections, bookmarks/highlights, listening sessions/history, scraper configs, user settings, playback-speed overrides, and bulk export jobs.
- DAOs are in `data/local/dao/`; repositories and use cases enforce write boundaries.

## Playback

- Orchestration: `domain/player/AudiobookPlaybackCoordinator.kt`.
- Linked-edition audio resume carries mirrored percentage progress through to the player and waits for a known book duration before seeking; ordinary audio resume keeps its saved millisecond position.
- Local/remote resolution: `DefaultAudiobookStreamResolver.kt`, `AudiobookStreamResolver.kt`, `RemoteAudioUrlPolicy.kt`.
- Media3 service/player: `PlaybackService.kt`, `ForgePlayerManager.kt`, `PlaybackProgressTracker.kt`.
- `PlaybackPhase.kt` exposes buffering, audio-focus wait, reconnecting, and terminal failures to the full player and mini-player; failed recovery offers retry and book/source navigation.
- Android Auto / Automotive: the application declares `com.google.android.gms.car.application` → `@xml/automotive_app_desc`. `CarMediaSessionCallback` uses `CarMediaControllerPolicy` to accept trusted controllers, Android Auto / Automotive media hosts, and debug Media Controller Test packages. DHU/MCT testing steps are in `BUILD.md`.
- `STREAM_FIRST`/`DOWNLOAD_FIRST` selection and per-book overrides are resolved by `AudiobookDeliveryPreferenceResolver.kt` and `AudiobookDeliveryPlan.kt`.
- Remote playback requires HTTPS. Debug-only local development HTTP is limited to loopback/emulator hosts; local filesystem playback does not use this policy.
- Provider refresh descriptors store durable TorBox/Real-Debrid identities and file IDs, never signed resolved URLs.

## Sources and imports

- Catalogue integrations: `AudibleRepository`, `OpenLibraryRepository`, and `GoogleBooksRepository`.
- Custom source contract/parser/import: `domain/scraper/ScraperConfigContract.kt`, `JsonScraperParser.kt`, `ScraperConfigImporter.kt`, `AdapterScraperConverter.kt`.
- Runtime requests/mapping: `ScraperEngine.kt`.
- Detail searches: `ui/screens/detail/SourceSearchCoordinator.kt` uses at most two first-page requests under one 30-second deadline. Successful empty/unsuitable exact searches can broaden to title-only; provider errors cannot. Broader rows stay manually selectable and are excluded from automatic recommendations. Query editing and Retry preserve the requested media type.
- Source HTTP cancellation covers headers and body consumption; cancelling a search cancels the OkHttp call and closes its response. `CoverArtEnricher.kt` prioritizes up to 24 candidates, shares four lookup slots and in-flight work per detail model, uses a bounded 64-entry/15-minute image cache, and batches generation-checked updates.
- Source persistence/UI: `ScraperConfigRepository.kt`, `ui/screens/sources/`.
- Persisted scraper configs contain non-sensitive definitions plus opaque secret references. API-key, bearer, and basic credentials are stored in the Android Keystore-backed `EncryptedScraperSecretStore`; legacy inline credentials are migrated at startup or fail closed for re-entry.
- Local file import: `data/import/`, with managed files under `filesDir/imports/`.
- Manual metadata editing: `ui/screens/detail/MetadataEditForm.kt` and the editor dialog in `BookDetailScreen.kt` cover title, author, narrator, language, edition, release date, description, series, and artwork. `domain/metadata/ReleaseDateFormat.kt` parses and displays partial publication dates; `domain/metadata/ArtworkCandidates.kt` builds the cover picker's options from the item and the provider search already running on the detail screen.
- Cover artwork picked from the device is copied by `data/storage/ArtworkStore.kt` into `filesDir/artwork/` and referenced as a `file://` URL, because the picker's grant is one-shot. That directory is deliberately outside the FileProvider boundary — nothing shares artwork outward.
- EPUB/PDF/MOBI readers: `domain/epub/`, `domain/pdf/`, `domain/mobi/`, and `ui/screens/reader/`.

## Debrid and download architecture

- Provider APIs/mapping: `TorBoxRepository.kt`, `RealDebridRepository.kt`, `data/remote/`.
- Durable identities: provider IDs and `TorBoxSourceIdentity`/`RealDebridSourceIdentity` metadata. Provider-resolved URLs are response data only.
- Download worker: `domain/download/DebridDownloadRetryWorker.kt` with `DebridDownloadLocks`, cancellation markers, pause/resume via `DownloadQueueController`, bounded retry, foreground promotion policy, and startup recovery. Paused rows are skipped by batch recovery; cancel still persists its marker before WorkManager is asked to stop.
- `DownloadAttemptRunner` gives item-specific and batch work the same post-transfer retry decision. `DownloadStatusPresenter` supplies safe status copy; `DownloadActivityStore` shares transient byte/speed measurements with the app. Unknown-length responses retain actual bytes, and multipart progress uses byte totals rather than equal part weighting.
- Home retains failed queue items and links to `DownloadsScreen`; book details share status and live activity. Download outcome notifications open the affected book, while the summary opens Downloads.
- Storage/download safety: `data/download/AppStorageDownloader.kt`, `data/storage/ManagedStorageRoots.kt`, `DownloadRecordIntegrity.kt`, and `MultipartDownloadResumePolicy.kt`.
- App-managed downloads are under `filesDir/downloads/`; transfers use temporary files and collision-safe finalisation. Multipart records retain file identity/local progress, not provider download URLs.
- `TransferIdentityPolicy.kt` names durable private partials independently of resolved URL and filename. Strong ETag/Last-Modified sidecars support validated Range/If-Range resume; mismatched ranges restart safely. Startup retains pending/paused/failed transfers for retry, while cancellation/removal retires their partials under the download lock. Sidecars contain no credentials or URLs.
- `DownloadSummaryState.kt` aggregates worker progress process-wide and throttles summary construction/posting to one second. Lifecycle transitions bypass the throttle, and retired transfers reject late progress until explicitly restarted.
- File sharing is limited by `res/xml/file_provider_paths.xml` to `filesDir/downloads/` and `filesDir/imports/`; the provider is not exported.

## Backup and privacy boundaries

- Export/import: `data/backup/BackupExportUseCase.kt` and `BackupImportUseCase.kt`.
- `BackupSanitizer` is applied at both export and import boundaries. Backups omit local filesystem paths, `file://` cover URLs for device-picked artwork, provider remote URLs, multipart `downloadUrl` values, debrid credentials, and scraper secrets. Authenticated scraper definitions restore as requiring credential re-entry.
- Debrid credentials: `data/remote/auth/EncryptedTokenProvider.kt`.
- Scraper credentials: `data/remote/auth/EncryptedScraperSecretStore.kt`.
- Android backup/device-transfer rules exclude both encrypted stores, databases, downloads, and backup files.
- Current data handling is documented in `docs/privacy-policy.md`.
- Third-party outage triage is documented in `docs/provider-outages.md`. The app has no status backend; local library and already-downloaded files stay available.

## Testing

- Unit tests: `app/src/test/`.
- Performance harness: `benchmark/` targets the isolated `performance` application variant (`com.forgeandfable.benchmark`) with benchmark-only local fixtures. `BUILD.md` documents profile generation and promotion into release profile inputs; emulator measurements are not physical-device speed claims.
- Instrumentation tests: `app/src/androidTest/`, especially `AppDatabaseMigrationTest.kt` for v20→latest, v23→v24, v24→v25, v25→v26, v26→v27, v27→v28, and v28→v29.
- The full CI check keeps unit tests, lint, debug build, release lint/build/R8, OSV, and Gitleaks. A separate API 35 emulator job makes Room migration tests mandatory.

## GitHub/release status

- The workflow creates a dated debug alpha release on pushes to `main`; CI release artifacts are unsigned unless upload-key configuration is supplied. Local Play upload signing is supported. Closed-test v6 was submitted on 7 September 2026, then withdrawn at the owner's request to add reviewer provider access. Changes remain pending; see `docs/CLOSED_TEST_RELEASE_CHECKLIST.md` and `docs/PLAY_REVIEW_ACCESS.md` before resubmitting.
- Do not treat open draft website/dev-environment PRs or historical markdown roadmaps as current architecture. Review their diffs against `main` before deciding whether they are obsolete or contain unique work.
