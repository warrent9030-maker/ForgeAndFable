# Forge & Fable agent guide

Forge & Fable is a local-first Android audiobook and ebook app built with Kotlin, Compose, Room, Hilt, Retrofit/OkHttp, Media3, WorkManager, and AndroidX Security Crypto.

## Read first

1. `PROJECT_MAP.md` is the authoritative current architecture, schema, data-flow, security-boundary, and test orientation.
2. `BUILD.md` is authoritative for local and CI build commands.
3. `docs/privacy-policy.md` describes current data handling.
4. `docs/provider-outages.md` is the support playbook for TorBox, Real-Debrid, catalogue, and scraper failures.

`docs/archive/ARCHITECTURE.md`, `docs/archive/CODEX_AUDIT.md`, and `docs/archive/new_features.md` are historical/reference records. They must not override `PROJECT_MAP.md` or current source code.

## Where things live

| Area | Start here |
| --- | --- |
| App entry and DI | `ForgeAndFableApp.kt`, `MainActivity.kt`, `di/AppModule.kt` |
| Current architecture | `PROJECT_MAP.md` |
| Room database | `data/local/AppDatabase.kt`, `data/local/dao/`, `data/local/entity/` |
| Repositories | `data/repository/LibraryRepository.kt` and feature repositories |
| Remote APIs and credentials | `data/remote/`, `data/remote/auth/` |
| Downloads and storage | `data/download/`, `data/storage/`, `domain/download/` |
| Backups and imports | `data/backup/`, `data/import/` |
| Scrapers | `domain/scraper/`, `ScraperConfigRepository.kt`, `EncryptedScraperSecretStore.kt` |
| Playback | `domain/player/`, `ui/screens/player/` |
| Readers | `domain/epub/`, `domain/pdf/`, `domain/mobi/`, `ui/screens/reader/` |
| Kindle export | `domain/export/`, `ui/screens/kindle/` |
| Metadata editing and artwork | `domain/metadata/`, `data/storage/ArtworkStore.kt`, `ui/screens/detail/MetadataEditForm.kt` |
| Tests | `app/src/test/`, `app/src/androidTest/` |

## Non-negotiable boundaries

- Keep the app local-first. Do not add accounts, a backend, analytics, or telemetry.
- Use JDK 17. See `BUILD.md` for the Android SDK and exact commands.
- Room is schema version 30. Add and register named migrations, keep `AppDatabase.VERSION` in step with the `@Database` version, update exported schemas, and extend `AppDatabaseMigrationTest.kt`; never add destructive fallback.
- `23->24` adds global `STREAM_FIRST` audiobook delivery preference and nullable per-book override.
- `26->27` adds `library_items.release_date`. A column added by a bare `ALTER TABLE` must not declare a `defaultValue` on its entity field, or upgraded and fresh databases disagree.
- `27->28` adds `library_items.edition_group_id` (indexed) and `progress.mirrored_from_item_id`, both by bare `ALTER TABLE`, so neither entity field declares a `defaultValue`.
- `28->29` adds only indexes on `library_items` — `added_at`, `(last_opened_at, added_at)` and `(download_status, added_at)` — so the library's order and download-state reads stop sorting the table in a temporary b-tree, and a `LIMIT`ed search can stop early.
- `29->30` reconciles the two shipped version-29 shapes: the versionCode 6 Play build's 28->29 added nullable `library_items.stream_prepare_torrent_id`, `stream_prepare_provider` and `stream_prepare_started_at` instead of main's indexes. Version 30 has both, and the migration adds only what is missing, so it must stay safe on either shape.
- Persist durable provider identities and file IDs. TorBox/Real-Debrid resolved URLs and multipart `downloadUrl` values are transient.
- Manual backups must pass through `BackupSanitizer`; they omit credentials, signed provider URLs, multipart download URLs, and local filesystem paths.
- The automatic copy is that same sanitized payload written to `filesDir/library-snapshot/` by `AutoBackupUseCase`, and it is what makes `allowBackup="true"` true. Never carry the Room database into cloud backup or device transfer, and never let a backup rule start excluding the snapshot directory: `BackupRulesTest` reads the rule files and fails on both.
- Scraper API-key, bearer, and basic credentials belong in the Keystore-backed `EncryptedScraperSecretStore`, not `ScraperConfigEntity.configJson`. Legacy inline credentials must migrate or fail closed for re-entry.
- Hold `DebridDownloadLocks`, preserve durable cancellation markers, use the bounded download retry policy, and establish foreground execution before long-running downloads.
- Release playback requires HTTPS for remote streams. Debug-only cleartext is limited by `RemoteAudioUrlPolicy` to loopback/emulator hosts; local filesystem playback remains supported.
- FileProvider sharing is limited to managed `downloads/` and `imports/` paths and remains `exported=false` with URI grants. `filesDir/artwork/` holds device-picked covers and stays outside that boundary.
- Never log, hardcode, or include real credentials. Redact provider errors and query credentials.

## Scoped rules

Read the matching `.cursor/rules/` file when working in player/download, Room, or scraper code. Keep those rules aligned with `PROJECT_MAP.md` and current source rather than historical audits.
