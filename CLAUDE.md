# Forge & Fable — LLM Codebase Guide

> A quick-reference map for understanding the ForgeAndFable codebase without reading all 225+ source files. Read this first; consult `PROJECT_MAP.md` for detailed architecture.

## Project at a Glance

**What it is**: Local-first Android audiobook/ebook library with optional cloud integrations (TorBox, Real-Debrid, Audible, Open Library, Google Books).

**Key principle**: Room database is the single source of truth. All UI reads come from reactive Room flows. Network responses persist to Room first; UI reacts to the Room change, not the network.

**Stack**: Jetpack Compose UI, Room persistence, Retrofit/OkHttp networking, Media3 playback, Hilt DI, WorkManager background jobs, kotlinx.serialization.

**Architecture**: Clean Architecture with four strict layers:
- **UI**: Compose screens + ViewModels (depend on repositories only)
- **Domain**: Business logic, use cases, orchestrators (framework-agnostic)
- **Data**: Room DAOs, Retrofit services, repositories (coordinate data sources)
- **DI**: Hilt bindings, app setup

---

## Directory Map

```
app/src/main/java/com/forgeandfable/
├── ui/                          # Compose UI layer
│   ├── screens/
│   │   ├── home/               # Library browser + source management
│   │   ├── detail/             # Book detail, download/play options
│   │   ├── player/             # Audiobook player UI
│   │   ├── reader/             # EPUB/PDF/MOBI reader
│   │   ├── discover/           # Search, browse, metadata enrichment
│   │   ├── sources/            # Scraper/provider config UI
│   │   ├── settings/           # App settings
│   │   ├── kindle/             # Kindle export screens
│   │   └── onboarding/         # First-run setup
│   ├── components/             # Reusable Compose components
│   ├── navigation/             # AppNavigation, routes
│   ├── theme/                  # Material Design 3 tokens (colors, typography)
│   └── model/                  # UI state data classes
│
├── domain/                      # Business logic (no Framework deps)
│   ├── model/                  # Domain models: LibraryItem, Progress, ScraperConfig
│   ├── player/                 # Playback orchestration
│   │   ├── AudiobookPlaybackCoordinator.kt
│   │   ├── DefaultAudiobookStreamResolver.kt
│   │   ├── PlaybackService.kt  # Media3 service backend
│   │   ├── ForgePlayerManager.kt
│   │   └── PlaybackProgressTracker.kt
│   ├── scraper/                # Data-driven custom scraper engine
│   │   ├── ScraperConfigContract.kt  # JSON schema definition
│   │   ├── JsonScraperParser.kt      # Validation + parsing
│   │   ├── ScraperEngine.kt          # HTTP + JSONPath pipeline
│   │   └── ScraperConfigSecurity.kt  # Contract validation
│   ├── download/               # Download coordination
│   │   ├── DebridDownloadRetryWorker.kt
│   │   ├── DebridDownloadLocks.kt
│   │   ├── ForegroundPromotionPolicy.kt
│   │   └── DownloadNotificationManager.kt
│   ├── export/                 # Kindle export, bulk operations
│   │   ├── KindleExportWorker.kt
│   │   ├── BulkExportJobQueue.kt
│   │   └── ExportStatusPoller.kt
│   ├── epub/                   # EPUB3 reader (HTML rendering via WebView)
│   ├── pdf/                    # PDF reader (Canvas-based)
│   ├── mobi/                   # MOBI/KF8 reader
│   └── sync/                   # Background sync workers
│
├── data/                       # Persistence + networking
│   ├── local/
│   │   ├── AppDatabase.kt      # Room DB (schema v30)
│   │   ├── dao/                # Data Access Objects
│   │   │   ├── LibraryItemDao.kt
│   │   │   ├── ProgressDao.kt
│   │   │   ├── ChapterDao.kt
│   │   │   ├── ScraperConfigDao.kt
│   │   │   ├── BookmarkDao.kt
│   │   │   ├── CollectionDao.kt
│   │   │   ├── ListeningSessionDao.kt
│   │   │   └── UserSettingsDao.kt
│   │   └── entity/             # Room entities
│   │       ├── LibraryItemEntity.kt
│   │       ├── ProgressEntity.kt
│   │       ├── ChapterEntity.kt
│   │       ├── ScraperConfigEntity.kt
│   │       └── [other entities...]
│   │
│   ├── remote/
│   │   ├── TorBoxApi.kt        # Retrofit interface
│   │   ├── RealDebridApi.kt
│   │   ├── GoogleBooksApi.kt
│   │   ├── auth/
│   │   │   ├── TokenInterceptor.kt        # Bearer token injection
│   │   │   ├── EncryptedTokenProvider.kt  # Credential storage
│   │   │   └── EncryptedScraperSecretStore.kt
│   │   ├── model/              # @Serializable DTOs
│   │   │   ├── TorBoxModels.kt
│   │   │   ├── RealDebridModels.kt
│   │   │   └── [other API models...]
│   │   └── SafeHttpLogger.kt   # Debug-safe logging
│   │
│   ├── repository/             # Data layer coordinators
│   │   ├── LibraryRepository.kt        # Single source of truth
│   │   ├── ScraperConfigRepository.kt
│   │   ├── TorBoxRepository.kt
│   │   ├── RealDebridRepository.kt
│   │   ├── ChapterRepository.kt
│   │   ├── GoogleBooksRepository.kt
│   │   ├── BulkExportRepository.kt
│   │   └── [other repositories...]
│   │
│   ├── backup/
│   │   ├── BackupExportUseCase.kt
│   │   ├── BackupImportUseCase.kt
│   │   ├── BackupSanitizer.kt        # Removes credentials, URLs, paths
│   │   ├── BackupJsonCodec.kt
│   │   └── BackupSchemaValidator.kt
│   │
│   ├── download/
│   │   ├── AppStorageDownloader.kt    # Safe file management
│   │   ├── MultipartDownloadResumePolicy.kt
│   │   ├── DownloadNetworkPolicy.kt
│   │   └── ManagedDownloadCleanup.kt
│   │
│   ├── import/                 # Local file import
│   │   ├── LocalFileImporter.kt
│   │   ├── LocalFileImportMetadata.kt
│   │   └── ImportLocalFilesUseCase.kt
│   │
│   └── metadata/               # Audio metadata extraction
│       ├── AudioMetadataReader.kt
│       └── Id3ChapterParser.kt
│
├── security/
│   ├── SensitiveDataRedactor.kt  # Log filtering
│   └── [other security utilities...]
│
├── di/
│   └── AppModule.kt            # Hilt @Module: DB, Retrofit, Repos
│
├── ForgeAndFableApp.kt         # @HiltAndroidApp entry point
└── MainActivity.kt             # Compose setContent host
```

---

## Database Schema (v30)

**Single source of truth**: All UI state comes from Room flows. Network operations write to Room first, then UI reacts.

### Core Entities

| Table | Role | Key Fields |
|-------|------|-----------|
| `library_items` | Books & audiobooks metadata | `id`, `title`, `author`, `source`, `sourceId` (unique), `mediaType`, `format`, `localPath`, `remoteUrl`, `releaseDate`, `editionGroupId` |
| `progress` | Shared playback/reading position | `libraryItemId` (FK), `progress` (0.0–1.0), `positionMs`, `currentPage`, `isCompleted`, `mirroredFromItemId` |
| `chapters` | Audio chapters from M4B/MP3/EPUB | `libraryItemId` (FK), `startTime`, `title`, `duration` |
| `bookmarks` | Ebook page markers | `libraryItemId` (FK), `pageNumber`, `timestamp` |
| `highlights` | Text selections from ebooks | `libraryItemId` (FK), `text`, `location`, `timestamp` |

### Organization

| Table | Role |
|-------|------|
| `collections` | User-defined groups of books |
| `collection_items` | Cross-ref: `collection_id` ↔ `library_item_id` |
| `listening_sessions` | Playback history (streaks, analytics) |

### Configuration

| Table | Role |
|-------|------|
| `scraper_configs` | Custom JSON scraper definitions (encrypted secrets stored separately) |
| `user_settings` | Singleton row: theme, delivery preference, playback speed defaults |
| `playback_speed_overrides` | Per-book speed preference |

### Jobs & Export

| Table | Role |
|-------|------|
| `bulk_export_jobs` | Async Kindle export tracking (status, progress, result) |

**Migrations**: Explicit v1→v2 through v29→v30. No destructive fallback. `MIGRATION_29_30` must stay safe on both shipped schema 29 shapes (main's indexes and the versionCode 6 Play build's `stream_prepare_*` columns); see `AGENTS.md`. Schema snapshots in `app/schemas/`.

---

## Key Patterns

### Pattern 1: Data-Driven Scraping

**The Problem**: How to support arbitrary external APIs without hardcoding each one?

**The Solution**: `ScraperContract` JSON schema.

```kotlin
// Users provide JSON like this:
{
  "name": "MyAPI",
  "baseUrl": "https://api.example.com",
  "endpoints": {
    "search": {
      "method": "GET",
      "path": "/search",
      "params": { "q": "{query}" },
      "responseMapping": {
        "itemsPath": "$.results",
        "titlePath": "$.title",
        "authorPath": "$.author"
      }
    }
  }
}

// ScraperEngine.search() handles everything:
// 1. Build URL with {query} substitution
// 2. Apply auth headers
// 3. HTTP request via OkHttp
// 4. Parse JSON response
// 5. Resolve JSONPath expressions
// 6. Map to LibraryItemEntity
// 7. Persist to Room
```

**Adding support for a new source**: Zero Kotlin code changes. Only provide valid JSON config.

---

### Pattern 2: Offline-First Reactive Architecture

**The Problem**: How to keep the UI responsive and always have fresh data without blocking on network?

**The Solution**: Room as the source of truth. All flows read from Room.

```
User Action (e.g., tap "Add Scraper")
  ↓
Validation (JsonScraperParser.validate)
  ↓
Persist to Room (ScraperConfigDao.insert)
  ↓
Room Flow auto-emits
  ↓
ViewModel collects → updates StateFlow
  ↓
Compose recomposes → UI updates
  ↓
(Separately) Background sync writes new items to Room
  ↓
Progress Flow emits → UI updates again (without user action)
```

**Why this matters**: The app is fully functional offline. Network failures don't block the UI. New data appears automatically as it syncs.

---

### Pattern 3: Playback Resolution at Runtime

**The Problem**: Should we stream or download? Local file or remote? How does user preference get applied?

**The Solution**: Multi-step resolution at play-time.

```kotlin
// BookDetailScreen decides what to do:
val deliveryPlan = AudiobookDeliveryPlan.resolve(
  globalPreference = STREAM_FIRST,        // from user settings
  bookOverride = null,                    // if null, use global
  hasLocalFile = true/false,
  hasDownload = true/false
)

// Result: PLAY_LOCAL, STREAM_REMOTE, or QUEUE_DOWNLOAD

// DefaultAudiobookStreamResolver then:
// 1. Checks if local file exists → play it
// 2. Checks if download cached → play it
// 3. Asks RemoteAudioUrlPolicy → get stream URL (HTTPS required)
// 4. Creates Media3 MediaItem with resolved URI
// 5. PlaybackService.start() hands off to Media3
```

**Key invariant**: Remote playback requires HTTPS. Debug HTTP is loopback-only for development.

---

### Pattern 4: Privacy Boundaries via Sanitization

**The Problem**: How to backup data safely without leaking credentials or URLs?

**The Solution**: `BackupSanitizer` applied at both export and import.

```kotlin
// Exported backups include:
✓ Library items (title, author, cover URL, progress)
✓ Collections and bookmarks
✓ Reading/playback progress
✓ User settings (theme, playback speed defaults)

// Backups omit:
✗ Provider credentials (TorBox, Real-Debrid, scraper API keys)
✗ Remote URLs (provider responses, CDN links, provider file IDs)
✗ Local filesystem paths
✗ Scraper secrets (stored separately in Keystore)

// On restore:
- Authenticated scrapers require credential re-entry
- Device transfer rules block databases and encrypted stores from cloud sync
```

**Implementation**: `BackupSanitizer` strips sensitive fields before JSON encoding. Same sanitizer runs on both export and import to catch schema drift.

---

### Pattern 5: Credential Storage Hierarchy

**The Problem**: Where do we safely store API keys, bearer tokens, and scraper secrets?

**The Solution**: Android Keystore-backed encryption.

```kotlin
// Provider tokens (TorBox, Real-Debrid):
EncryptedTokenProvider
  └─ Uses EncryptedSharedPreferences (Keystore-backed)

// Scraper API keys and bearer secrets:
EncryptedScraperSecretStore
  └─ Stores opaque secret references
  └─ Actual secrets encrypted in Keystore

// Legacy inline credentials:
// Migrated at startup or fail-closed for re-entry
```

**Key detail**: Persisted scraper configs hold the contract JSON + a secret reference, never the actual API key. On app uninstall, Keystore is cleared.

---

## Critical Files by Role

### Entry Points
- **`ForgeAndFableApp.kt`** — @HiltAndroidApp entry, app initialization
- **`MainActivity.kt`** — Single activity, Compose setContent host
- **`ui/navigation/AppNavigation.kt`** — NavHost with all routes

### Core ViewModels (Pattern Blocks)
- **`HomeViewModel`** — Library + sources list state
- **`BookDetailViewModel`** — Book detail, source resolution, download options
- **`PlayerViewModel`** — Playback state and controls
- **`DiscoverViewModel`** — Search + metadata enrichment
- **`SourcesViewModel`** — Scraper/provider management

### Database & Persistence
- **`AppDatabase.kt`** — Room DB class (v30, all entities, migrations 1→30)
- **`LibraryItemDao.kt`** — Books/audiobooks CRUD + reactive flows
- **`ProgressDao.kt`** — Progress tracking, last-active resolution
- **`ScraperConfigDao.kt`** — Scraper config management
- **`ChapterDao.kt`** — Chapter metadata

### Repository Layer (Coordinators)
- **`LibraryRepository.kt`** — Single source of truth; merges all data sources
- **`ScraperConfigRepository.kt`** — Scraper CRUD, status tracking
- **`TorBoxRepository.kt`** — TorBox API wrapper
- **`RealDebridRepository.kt`** — Real-Debrid API wrapper

### Business Logic (Domain)
- **`ScraperEngine.kt`** — HTTP + JSONPath + persistence (core of custom scraping)
- **`ScraperConfigContract.kt`** — JSON schema definition
- **`JsonScraperParser.kt`** — Validation + parsing of user JSON configs
- **`AudiobookPlaybackCoordinator.kt`** — Playback orchestration
- **`DefaultAudiobookStreamResolver.kt`** — Resolves local vs. remote playback
- **`DebridDownloadRetryWorker.kt`** — WorkManager download task
- **`BackupExportUseCase.kt`** — Export with sanitization
- **`BackupSanitizer.kt`** — Redaction logic (privacy boundaries)

### Security & Auth
- **`TokenInterceptor.kt`** — OkHttp interceptor, injects Bearer token
- **`EncryptedTokenProvider.kt`** — Credential storage via EncryptedSharedPreferences
- **`EncryptedScraperSecretStore.kt`** — Scraper secret storage
- **`SensitiveDataRedactor.kt`** — Log message filtering
- **`SafeHttpLogger.kt`** — Debug-safe HTTP logging

### DI & Setup
- **`AppModule.kt`** — Hilt bindings: Room, Retrofit clients, Repositories

---

## Build & Test

### Build Prerequisites
- **JDK 17** (or later)
- **Android SDK Platform 37.0** (minSdkVersion varies per module; check `build.gradle.kts`)

### Quick Build Commands
```bash
# Unit tests
./gradlew :app:testDebugUnitTest --no-daemon --console=plain

# Lint
./gradlew :app:lintDebug --no-daemon --console=plain

# Debug APK
./gradlew :app:assembleDebug --no-daemon --console=plain

# Release build (minified, unsigned)
./gradlew :app:lintRelease :app:assembleRelease :app:minifyReleaseWithR8 --no-daemon --console=plain
```

**Output**: Debug APK → `app/build/outputs/apk/debug/app-debug.apk`

### Testing Strategy
- **Unit tests**: `app/src/test/` — mock-based, no live APIs or provider accounts
- **Instrumentation tests**: `app/src/androidTest/` — esp. Room migration tests (v20→latest, v23→v24, v25→v26, v26→v27, v27→v28, v28→latest, and v29→v30 from both schema 29 shapes)
- **Merge gate**: `scripts/local-check.sh` — PRs merge on the local check run by Devin, with results reported on the PR: full unit tests, lint, debug build, unsigned release lint/build/R8/AAB, and Room migration instrumentation on a running emulator/device; OSV/Gitleaks run if installed. GitHub Actions (`build.yml`, `semgrep.yml`) are manual-only and GitHub does not enforce the gate. Push-to-main dated alpha releases no longer run automatically.

### Schemas & Migrations
- Room schema snapshots: `app/schemas/com.forgeandfable.data.local.AppDatabase/`
- Migrations: Explicit v1→2→...→30; no destructive fallback

---

## Dependency Graph (Simplified)

```
UI (Compose ViewModels)
  ↓ (depends on)
Domain (Repositories, Use Cases)
  ↓ (depends on)
Data (Room DAOs, Retrofit Services)
  ↑ (feeds)
Room (Single Source of Truth)
Retrofit (Network Responses)
```

**Key invariant**: UI never directly accesses DAO or Retrofit. All data flows through repositories.

---

## Common Tasks & Where to Look

| Task | Location |
|------|----------|
| **Add a new UI screen** | `ui/screens/{feature}/` + create ViewModel in same folder |
| **Modify database schema** | `data/local/entity/` + new migration in `AppDatabase.kt` |
| **Add a custom scraper source** | User provides JSON config; no code changes needed |
| **Add a new API integration** | `data/remote/` — add Retrofit interface + models, Repository wrapper |
| **Implement a background task** | Extend `CoroutineWorker` in `domain/` or use existing patterns in `download/`, `sync/` |
| **Change playback behavior** | Edit `AudiobookPlaybackCoordinator.kt`, `DefaultAudiobookStreamResolver.kt` |
| **Modify privacy/backup behavior** | `data/backup/BackupSanitizer.kt` + review `docs/privacy-policy.md` |
| **Store secrets securely** | Use `EncryptedTokenProvider` or `EncryptedScraperSecretStore`; never hardcode |

---

## Documentation Reference

- **`PROJECT_MAP.md`** ← Authoritative current architecture (read this for detailed flows)
- **`BUILD.md`** ← Build commands, Windows/device/emulator setup
- **`docs/archive/ARCHITECTURE.md`** ← Historical reference; broad design principles
- **`docs/privacy-policy.md`** ← Data handling, backup sanitization, compliance
- **`README.md`** ← High-level features and quick start
- **`TODO.md`** ← Deferred work and future improvements

---

## Quick Facts

- **Kotlin**: All source code is Kotlin (JVM + Android)
- **Compose UI**: No XML layouts; all UI in Compose
- **Reactive**: StateFlow for ViewModels, Flow for DAOs
- **Offline capable**: Full library functionality without network
- **Local-first**: All data persists to Room; network is optional
- **Privacy-first**: Credentials encrypted, backups sanitized, device transfer rules configured
- **Extensible**: Custom scrapers need only JSON; APIs via Retrofit + model classes
- **Testable**: Clean architecture + mock-friendly design; unit tests don't require live services

---

## For LLMs Unfamiliar with Android

- **Jetpack Compose**: Modern Android UI toolkit (declarative, React-like)
- **Room**: Android's type-safe SQLite wrapper (DAO pattern)
- **Hilt**: Dependency injection framework (compile-time DI graph)
- **WorkManager**: Background task scheduler (survives process death)
- **Media3 / ExoPlayer**: Audio/video playback library
- **Retrofit**: HTTP client (code-generated from interfaces)
- **OkHttp**: Underlying HTTP layer (interceptor-based request/response manipulation)
- **EncryptedSharedPreferences**: Key-value storage backed by Android Keystore (hardware-backed encryption)
