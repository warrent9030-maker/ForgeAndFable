# Forge & Fable architecture reference (historical sections)

> Current-state authority is `PROJECT_MAP.md`, with build and CI details in `BUILD.md`. This broad reference contains older snapshots and design context; check schema version, credential handling, provider URL persistence, and current flows against the source map before making changes.

> **A local-first, hybrid audiobook and e-reader Android application.**  
> Built with Jetpack Compose, Room, Hilt, Retrofit, and a fully data-driven custom scraper engine.

---

## Table of Contents

1. [Project Structure](#1-project-structure)
2. [UI Translation: HTML → Jetpack Compose](#2-ui-translation-html--jetpack-compose)
3. [Room Data Models](#3-room-data-models)
4. [TorBox API Integration](#4-torbox-api-integration)
5. [Custom Scraper Engine](#5-custom-scraper-engine)
6. [Data Flow: Adding a JSON Scraper](#6-data-flow-adding-a-json-scraper)
7. [Architecture Principles](#7-architecture-principles)

---

## 1. Project Structure

```
ForgeAndFable/
│
├── app/
│   ├── build.gradle.kts
│   └── src/main/java/com/forgeandfable/
│       │
│       ├── ForgeAndFableApp.kt              # @HiltAndroidApp — application entry point
│       ├── MainActivity.kt                  # Single-activity host with Compose setContent
│       │
│       ├── ui/
│       │   ├── theme/
│       │   │   ├── Color.kt                 # ~50 exact dark palette tokens from HTML
│       │   │   ├── Type.kt                  # Literata (display) + Inter (body) typography
│       │   │   ├── Shape.kt                 # Rounded corner tokens (4dp–16dp)
│       │   │   └── Theme.kt                 # Dark-only MaterialTheme wrapping all tokens
│       │   │
│       │   ├── navigation/
│       │   │   └── AppNavigation.kt         # NavHost with HOME/DISCOVER/SOURCES/STATS/SETTINGS
│       │   │
│       │   ├── components/
│       │   │   └── SharedComponents.kt      # BottomNavBar, TopAppBar, ToggleCard, ProviderCard, MiniPlayer
│       │   │
│       │   └── screens/
│       │       ├── home/
│       │       │   ├── HomeScreen.kt        # Primary "Sources Management" → Home/Library screen
│       │       │   └── HomeViewModel.kt     # State management for providers + progress tracking
│       │       ├── discover/
│       │       │   └── DiscoverScreen.kt    # Featured horizontal scroll, genres grid, trending list, new arrivals
│       │       └── stats/
│       │           └── StatsScreen.kt       # Reading/listening streak, stats cards, activity chart, badges
│       │
│       ├── data/
│       │   ├── local/
│       │   │   ├── AppDatabase.kt           # Room database (historical tree; see PROJECT_MAP)
│       │   │   ├── dao/
│       │   │   │   ├── LibraryItemDao.kt    # CRUD + progress-joined reactive flows
│       │   │   │   ├── ScraperConfigDao.kt  # Provider configuration CRUD
│       │   │   │   ├── ProgressDao.kt       # Playback/reading progress tracking
│       │   │   │   └── UserSettingsDao.kt   # Singleton settings row
│       │   │   └── entity/
│       │   │       ├── LibraryItemEntity.kt # Books & audiobooks
│       │   │       ├── ScraperConfigEntity.kt
│       │   │       ├── ProgressEntity.kt    # FK → library_items
│       │   │       └── UserSettingsEntity.kt
│       │   │
│       │   ├── remote/
│       │   │   ├── TorBoxApi.kt             # Retrofit service interface
│       │   │   ├── auth/
│       │   │   │   ├── TokenInterceptor.kt  # OkHttp Interceptor for Bearer injection
│       │   │   │   └── EncryptedTokenProvider.kt # Provider tokens in encrypted prefs
│       │   │   └── model/
│       │   │       └── TorBoxModels.kt      # @Serializable request/response DTOs
│       │   │
│       │   └── repository/
│       │       ├── LibraryRepository.kt     # Single source of truth for library + progress
│       │       ├── ScraperConfigRepository.kt
│       │       └── TorBoxRepository.kt      # Result-wrapped TorBox API calls
│       │
│       ├── domain/
│       │   ├── model/
│       │   │   ├── LibraryItem.kt           # Clean domain models (decoupled from Room)
│       │   │   ├── ScraperConfig.kt
│       │   │   └── Progress.kt
│       │   └── scraper/
│       │       ├── ScraperConfigContract.kt # Self-describing JSON config schema
│       │       ├── JsonScraperParser.kt     # Validate + deserialize raw JSON → ScraperContract
│       │       └── ScraperEngine.kt         # HTTP fetch + JSONPath mapping → Room entities
│       │
│       └── di/
│           └── AppModule.kt                 # Hilt @Module — provides DB, OkHttp, Retrofit, Repos
```

---

## 2. UI Translation: HTML → Jetpack Compose

The HTML designs (`forgeandfable.html`) contain **three** full screen designs built with Tailwind CSS. Each has been translated to a Compose screen that preserves the exact visual language.

### 2.1 Color Palette (from HTML Tailwind config)

All colors are defined in `ui/theme/Color.kt` as `Color` constants:

| Token | Hex | Usage |
|---|---|---|
| `background` / `surface` | `#0B1326` | Deep slate — main canvas |
| `surface-dim` | `#0B1326` | Top bar backdrop |
| `surface-container-low` | `#131B2E` | Cards, provider items |
| `surface-container` | `#171F33` | Section backgrounds |
| `surface-container-high` | `#222A3D` | Elevated surfaces |
| `surface-container-highest` | `#2D3449` | Input fields, toggle track |
| `primary` | `#FFC174` | Warm amber — headlines, accents |
| `primary-container` | `#F59E0B` | Vibrant amber — buttons, active toggles |
| `on-surface` | `#DAE2FD` | Primary text |
| `on-surface-variant` | `#D8C3AD` | Secondary / muted text |
| `error` | `#FFB4AB` | Failed connection status |

### 2.2 Typography (from HTML font config)

| Style | Font | Size | Weight | Line Height |
|---|---|---|---|---|
| `displayLarge` | Literata | 40px | 700 | 48px |
| `headlineLarge` | Literata | 32px | 600 | 40px |
| `headlineMedium` | Literata | 24px | 600 | 32px |
| `headlineSmall` | Literata | 20px | 500 | 28px |
| `bodyMedium` | Inter | 16px | 400 | 24px |
| `bodySmall` | Inter | 14px | 400 | 20px |
| `labelLarge` | Inter | 14px | 600 | 20px |
| `labelMedium` | Inter | 12px | 500 | 16px |

### 2.3 Screen-by-Screen Mapping

#### Home / Library Screen (`HomeScreen.kt`)

Maps from the **Sources Management** HTML page.

```
┌─ TopAppBar ──────────────────────────────────────┐
│  👤          Forge & Fable                  ⚙️   │
├──────────────────────────────────────────────────┤
│  Sources Management                                │
│  Configure data providers and custom scrapers.    │
│                                                    │
│  ┌── TorBox Connection ──────── [●━━━━○] ──────┐  │
│  │ ☁️  TorBox Connection                        │  │
│  │    Sync via external gateway                  │  │
│  └──────────────────────────────────────────────┘  │
│                                                    │
│  ADD CUSTOM SCRAPER                                │
│  ┌────────────────────────────────────────┐        │
│  │ 🔗  Enter URL or raw JSON              │        │
│  └────────────────────────────────────────┘        │
│  ┌─ ➕  Add Provider ─────────────────────────┐    │
│  └────────────────────────────────────────────┘    │
│                                                    │
│  ACTIVE PROVIDERS                                  │
│  ┌── 🌐  Standard Scraper  ──── v2.1.4 • Default ─── 🗑️ ┐
│  └───────────────────────────────────────────────────┘    │
│  ┌── 📖  Fantasy Source  ───── v1.0.2 • Custom ──── 🗑️ ┐
│  └───────────────────────────────────────────────────┘    │
│  ┌── 🔬  Academic Journals DB ─ Connection Failed ─ 🔄 ┐ │
│  └───────────────────────────────────────────────────┘    │
├──────────────────────────────────────────────────────────┤
│  📚        🔍        📖        📊                       │
│  Library   Discover   Sources   Stats                   │
└──────────────────────────────────────────────────────────┘
```

#### Discover Screen (`DiscoverScreen.kt`)

Maps from the **Discover** HTML page with featured horizontal scroll, genres grid, trending list, and new arrivals grid.

#### Stats Screen (`StatsScreen.kt`)

Maps from the **Stats** HTML page with streak card, time listened/pages read stats, activity bar chart, and badges grid.

All screens share the same `MiniPlayer` overlay and `BottomNavBar` components.

---

## 3. Room Data Models

### 3.1 Entity Relationship Diagram

```
  ┌───────────────────┐          ┌──────────────────┐
  │  user_settings    │          │  scraper_configs │
  │  ──────────────   │          │  ──────────────  │
  │  id: 1 (PK)      │          │  id (PK)         │
  │  tor_box_api_key  │          │  name            │
  │  tor_box_enabled  │          │  version         │
  │  playback_speed   │          │  config_json     │
  │  font_size        │          │  source_type     │
  │  ...              │          │  status          │
  └───────────────────┘          └──────────────────┘

  ┌─────────────────────────────────────────┐
  │           library_items                 │
  │  ─────────────────────────────────────  │
  │  id (PK)                               │
  │  title + author (INDEX)                │
  │  media_type (AUDIOBOOK | EBOOK)        │
  │  format (EPUB | PDF | MP3 | M4B)       │
  │  source + source_id (UNIQUE INDEX)     │
  │  cover_url, file_size, duration_ms     │
  │  page_count, remote_url, local_path    │
  │  added_at, last_opened_at, is_finished │
  └───────────────┬─────────────────────────┘
                  │ 1
                  │
                  │ * (FK: CASCADE DELETE)
                  ▼
  ┌─────────────────────────────────────────┐
  │              progress                   │
  │  ─────────────────────────────────────  │
  │  id (PK)                               │
  │  library_item_id (FK, UNIQUE INDEX)    │
  │  progress (0.0–1.0)                    │
  │  current_chapter, current_page         │
  │  position_ms, last_updated_at          │
  │  is_completed                          │
  └─────────────────────────────────────────┘
```

### 3.2 Key Entity: `LibraryItemEntity`

```kotlin
@Entity(
    tableName = "library_items",
    indices = [
        Index(value = ["title", "author"]),
        Index(value = ["source", "source_id"], unique = true),
    ],
)
data class LibraryItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val author: String,
    val description: String = "",
    val coverUrl: String? = null,
    val mediaType: MediaType,
    val format: MediaFormat,
    val source: ContentSource,
    val sourceId: String = "",
    val fileSize: Long = 0L,
    val durationMs: Long = 0L,
    val pageCount: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long? = null,
    val isFinished: Boolean = false,
    val remoteUrl: String? = null,
    val localFilePath: String? = null,
)
```

### 3.3 Key Entity: `ScraperConfigEntity`

```kotlin
@Entity(tableName = "scraper_configs")
data class ScraperConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val version: String = "1.0.0",
    val configJson: String,              // The raw JSON contract
    val sourceType: ScraperSourceType,    // URL | PASTED_JSON | LOCAL_FILE
    val sourceUrl: String? = null,
    val isDefault: Boolean = false,
    val isActive: Boolean = true,
    val status: ScraperStatus,            // ACTIVE | ERROR | DISABLED
    val lastSyncAt: Long? = null,
    val errorMessage: String? = null,
)
```

### 3.4 Key Entity: `ProgressEntity`

```kotlin
@Entity(
    tableName = "progress",
    foreignKeys = [ForeignKey(
        entity = LibraryItemEntity::class,
        parentColumns = ["id"],
        childColumns = ["library_item_id"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["library_item_id"], unique = true)],
)
data class ProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val libraryItemId: Long,           // FK → library_items
    val progress: Double = 0.0,        // 0.0–1.0 normalised
    val currentChapter: String? = null,
    val currentPage: Int = 0,
    val positionMs: Long = 0L,
    val lastUpdatedAt: Long = System.currentTimeMillis(),
    val isCompleted: Boolean = false,
)
```

### 3.5 Domain Models

Separate data classes in `domain/model/` mirror these entities without Room annotations, enforcing clean architecture boundaries. Converters (`toDomain()`) live in the repository layer.

---

## 4. TorBox API Integration

### 4.1 Retrofit Interface

```kotlin
interface TorBoxApi {

    @GET("torrents/search")
    suspend fun search(
        @Query("query") query: String,
        @Query("type") type: String = "all",
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20,
    ): TorBoxSearchResponse

    @GET("torrents/checkcached")
    suspend fun checkCached(@Query("hash") hash: String): TorBoxCacheResponse

    @POST("torrents/directdl")
    suspend fun directDownload(@Body request: TorBoxDownloadRequest): TorBoxDownloadResponse

    @GET("torrents/mylist")
    suspend fun myDownloads(
        @Query("page") page: Int = 1,
        @Query("per_page") perPage: Int = 20,
    ): TorBoxSearchResponse

    @POST("torrents/delete")
    suspend fun deleteDownload(@Query("download_id") downloadId: String): TorBoxDownloadResponse
}
```

### 4.2 Authentication Chain

```
  ┌──────────────────────┐
  │   TorBoxRepository   │  (uses TorBoxApi)
  └────────┬─────────────┘
           │
  ┌────────▼─────────────┐
  │   Retrofit (TorBox)  │  baseUrl = "https://api.torbox.app/v1/"
  │   + kotlinx.serialization converter
  └────────┬─────────────┘
           │
  ┌────────▼─────────────┐
  │   OkHttpClient       │
  │   ├─ TokenInterceptor  → injects "Authorization: Bearer <key>"
  │   └─ HttpLoggingInterceptor
  └────────┬─────────────┘
           │
  ┌────────▼─────────────┐
  │ EncryptedTokenProvider │  reads provider tokens from encrypted prefs
  └──────────────────────┘
```

The `TokenProvider` interface keeps auth transport-independent; production uses `EncryptedSharedPreferences`, while a Room-backed provider remains available for local/test wiring without changing the interceptor.

### 4.3 DTO Models

All request/response models are `@Serializable` data classes in `data/remote/model/TorBoxModels.kt`, including:

- `TorBoxSearchRequest` / `TorBoxSearchResponse` / `TorBoxSearchResult`
- `TorBoxCacheRequest` / `TorBoxCacheResponse` / `TorBoxCacheData`
- `TorBoxDownloadRequest` / `TorBoxDownloadResponse` / `TorBoxDownloadData`

---

## 5. Custom Scraper Engine

### 5.1 The JSON Contract Schema (`ScraperConfigContract.kt`)

The engine is **fully data-driven**. Users provide a JSON configuration that describes how to reach an external source and map its responses. The schema is:

```kotlin
@Serializable
data class ScraperContract(
    val name: String,                    // Display name
    val version: String,                 // Version string
    val baseUrl: String,                 // API base URL
    val auth: AuthConfig? = null,        // Optional auth (api-key, bearer, basic)
    val endpoints: EndpointsConfig,      // Endpoint definitions
    val headers: Map<String, String>,    // Global HTTP headers
)

@Serializable
data class EndpointsConfig(
    val search: EndpointDef,             // REQUIRED — search endpoint
    val metadata: EndpointDef? = null,   // Single-item metadata
    val trending: EndpointDef? = null,   // Trending items
    val newReleases: EndpointDef? = null, // New releases
)

@Serializable
data class EndpointDef(
    val method: HttpMethod,              // GET or POST
    val path: String,                    // Relative path from baseUrl
    val params: Map<String, String>,     // Query params (supports {query} substitution)
    val headers: Map<String, String>,    // Per-endpoint headers
    val body: String? = null,            // POST body template
    val responseMapping: ResponseMapping, // Maps JSON response → fields
)

@Serializable
data class ResponseMapping(
    val itemsPath: String = "$",          // JSONPath to result array
    val titlePath: String = "$.title",
    val authorPath: String = "$.author",
    val coverUrlPath: String? = null,
    val mediaTypePath: String? = null,
    val descriptionPath: String? = null,
    val formatPath: String? = null,
    val durationPath: String? = null,
    val pageCountPath: String? = null,
    val idPath: String = "$.id",
)
```

### 5.2 Example JSON Configuration

```json
{
  "name": "Fantasy Source",
  "version": "1.0.0",
  "description": "Scrapes the Fantasy API for books and audiobooks",
  "baseUrl": "https://fantasy-api.example.com/v1",
  "auth": {
    "type": "api-key",
    "key": "abc123",
    "headerName": "X-API-Key"
  },
  "endpoints": {
    "search": {
      "method": "GET",
      "path": "/search",
      "params": { "q": "{query}", "type": "book" },
      "headers": {},
      "responseMapping": {
        "itemsPath": "$.results",
        "titlePath": "$.title",
        "authorPath": "$.author",
        "coverUrlPath": "$.cover_image",
        "mediaTypePath": "$.media_type",
        "descriptionPath": "$.synopsis",
        "idPath": "$.id"
      }
    }
  },
  "headers": {
    "User-Agent": "ForgeAndFable/1.0"
  }
}
```

### 5.3 Engine Pipeline (`ScraperEngine.kt`)

```
  ┌──────────────────────┐
  │  ScraperConfigEntity  │  (from Room)
  │  .configJson          │
  └────────┬─────────────┘
           │
           ▼
  ┌──────────────────────┐
  │  JsonScraperParser   │  parse(rawJson) → ScraperContract?
  └────────┬─────────────┘
           │
           ▼
  ┌──────────────────────┐
  │  Build URL           │  baseUrl + path + params (with {query} substitution)
  └────────┬─────────────┘
           │
           ▼
  ┌──────────────────────┐
  │  Build HTTP Request  │  method, headers (global + endpoint + auth), body
  └────────┬─────────────┘
           │
           ▼
  ┌──────────────────────┐
  │  OkHttpClient        │  execute() on Dispatchers.IO
  └────────┬─────────────┘
           │
           ▼
  ┌──────────────────────┐
  │  Parse JSON          │  kotlinx.serialization → JsonElement
  └────────┬─────────────┘
           │
           ▼
  ┌──────────────────────┐
  │  JSONPath Resolver   │  resolve itemsPath → JsonArray
  └────────┬─────────────┘
           │
           ▼
  ┌─────────────────────────────────────────────┐
  │  Map each element → LibraryItemEntity        │
  │  titlePath, authorPath, coverUrlPath, ...    │
  │  Infer MediaType / MediaFormat from strings  │
  └─────────────────────────────────────────────┘
           │
           ▼
  ┌──────────────────────┐
  │  LibraryRepository   │  insertAll() → Room
  └──────────────────────┘
```

---

## 6. Data Flow: Adding a JSON Scraper

This is the end-to-end sequence when a user adds a custom JSON scraper.

### Step-by-step

```
USER ACTION
    │
    │  Pastes raw JSON (or URL) into the text field
    │  Taps "Add Provider" button
    ▼
┌──────────────────────────────────────────────────────────────────┐
│  VALIDATION PHASE (UI thread → coroutine)                        │
│                                                                  │
│  JsonScraperParser.validate(rawJson)                             │
│  1. Attempts ktx.serialization → decodeFromString<ScraperContract> │
│  2. Checks business rules:                                       │
│     - baseUrl must not be blank                                  │
│     - endpoints.search.path must not be blank                    │
│  3. Returns ValidationResult:                                    │
│     - Valid(contract)   → proceed to persist                     │
│     - Invalid(reason)   → show error snackbar (stop)             │
└──────────────────────────────────────────────────────────────────┘
        │  VALID
        ▼
┌──────────────────────────────────────────────────────────────────┐
│  PERSISTENCE PHASE (via ViewModel → Repository)                  │
│                                                                  │
│  1. ScraperConfigRepository.add(config)                          │
│     a. Wrap parsed fields into ScraperConfigEntity:              │
│        .name        = contract.name                              │
│        .version     = contract.version                           │
│        .configJson  = rawJson (original, for re-parsing)         │
│        .sourceType  = PASTED_JSON (or URL)                       │
│        .isActive    = true                                       │
│        .status      = ACTIVE                                     │
│     b. If config.isDefault == true: clearDefaultFlag() on all    │
│     c. scraperConfigDao.insert() → returns new Row ID            │
│                                                                  │
│  2. Room's Flow<List<ScraperConfigEntity>> auto-emits            │
│     → HomeViewModel collects → HomeUiState.providers updates     │
│     → HomeScreen recomposes → new card appears in "Active        │
│       Providers" list                                            │
└──────────────────────────────────────────────────────────────────┘
        │
        ▼
┌──────────────────────────────────────────────────────────────────┐
│  SYNC PHASE (background — triggered by WorkManager or manual)   │
│                                                                  │
│  1. ScraperConfigRepository.getById(id) → entity                 │
│  2. JsonScraperParser.parse(entity.configJson) → ScraperContract │
│  3. ScraperEngine.search(contract, query="")                     │
│     a. Build URL with baseUrl + search.path                      │
│     b. Apply headers (global, endpoint, auth)                    │
│     c. Execute HTTP request via OkHttpClient                     │
│     d. Parse JSON response body                                  │
│     e. Resolve itemsPath JSONPath → array                        │
│     f. For each element:                                         │
│        - Resolve titlePath, authorPath, coverUrlPath, etc.       │
│        - Infer MediaType (AUDIOBOOK/EBOOK) from mediaTypePath    │
│        - Infer MediaFormat from formatPath                       │
│        - Construct LibraryItemEntity                             │
│     g. LibraryRepository:                                        │
│        - For each item: check if (source, sourceId) exists       │
│        - Insert new items → Room                                 │
│        - Update existing items if changed                        │
│                                                                  │
│  4. On success: update status to ACTIVE                          │
│     On failure: update status to ERROR + set errorMessage        │
│     → Room emits → UI updates provider card status               │
└──────────────────────────────────────────────────────────────────┘
```

### Reactive UI Updates

Every step of the flow that writes to Room triggers automatic UI updates because:

1. **DAOs return `Flow<>`** — `scraperConfigDao.observeAll()`, `libraryItemDao.observeAllWithProgress()`
2. **ViewModels collect** flows and update `StateFlow<HomeUiState>`
3. **Compose recomposes** based on state changes

This means: when a scraper syncs new items, the library count updates without any manual refresh logic. When a provider's status changes to ERROR, the card opacity and icon update reactively.

---

## 7. Architecture Principles

### 7.1 Offline-First

| Layer | Strategy |
|---|---|
| **Data storage** | Room is the single source of truth. All UI reads come from Room flows. |
| **Writes** | Network responses are written to Room first; the UI reacts to the Room change, not the network callback. |
| **Network failures** | The app is fully functional without connectivity. Library items, progress, and settings are always available. |
| **Sync** | A background sync layer (WorkManager in production) can re-sync progress and fetch new metadata when connectivity returns. |

### 7.2 Clean Architecture

```
  ┌──────────┐     ┌──────────┐     ┌─────────────┐     ┌──────────┐
  │   UI     │────▶│ ViewModel │────▶│  Repository │────▶│   Data   │
  │ Compose  │     │ (State)  │     │ (Coordinator)│    │ Room /   │
  │ Screens  │◀────│ StateFlow│◀────│   + Mapper   │◀───│ Retrofit │
  └──────────┘     └──────────┘     └─────────────┘     └──────────┘
                                        │
                                   ┌────▼────┐
                                   │  Domain │
                                   │  Models │
                                   └─────────┘
```

- **UI layer** depends on ViewModels (never directly on data layer)
- **ViewModels** depend on Repositories (never directly on DAOs or Retrofit)
- **Repositories** map between data layer entities and domain models
- **Domain models** have zero framework dependencies

### 7.3 Unified Progress Tracking

Both audiobook playback position and ebook reading position use the same `ProgressEntity` table. The `MiniPlayer` composable observes `ProgressDao.observeLastActive()` — a flow emitting the most recently updated in-progress item regardless of media type. This means:

- One mini-player drives both audiobooks and ebooks
- Resume behaviour is unified: tap the mini-player → jump to last position
- `LibraryRepository.saveProgress()` atomically updates progress + sets `lastOpenedAt`

### 7.4 Data-Driven Scraping

The `ScraperContract` is the schema definition. The `ScraperEngine` uses it to:

- Build URLs with `{query}` parameter substitution
- Apply any authentication method (api-key, bearer, basic, or none)
- Parse responses using JSONPath expressions
- Infer media type and format from string values
- Map to Room entities ready for persistence

Adding support for a completely new external source requires **zero Kotlin code changes** — only a valid JSON configuration. This is the key extensibility mechanism of the app.

---

## Build Configuration Notes

The project requires these dependencies (configure in `libs.versions.toml` or directly):

```kotlin
// Compose BOM
implementation(platform("androidx.compose:compose-bom:2024.10.00"))
implementation("androidx.compose.material3:material3")
implementation("androidx.compose.ui:ui")
implementation("androidx.compose.ui:ui-tooling-preview")
debugImplementation("androidx.compose.ui:ui-tooling")

// Navigation
implementation("androidx.navigation:navigation-compose:2.8.0")

// Lifecycle + ViewModel
implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.0")
implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.0")

// Hilt
implementation("com.google.dagger:hilt-android:2.52")
kapt("com.google.dagger:hilt-compiler:2.52")
implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

// Room
implementation("androidx.room:room-runtime:2.6.1")
implementation("androidx.room:room-ktx:2.6.1")
kapt("androidx.room:room-compiler:2.6.1")

// Retrofit + OkHttp
implementation("com.squareup.retrofit2:retrofit:2.11.0")
implementation("com.squareup.okhttp3:okhttp:4.12.0")
implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.0")
implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")

// Coil (for image loading)
implementation("io.coil-kt:coil-compose:2.7.0")
```
