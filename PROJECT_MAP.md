# Forge & Fable Project Map

Use this as the quick orientation file for future Codex/chat sessions. It is intentionally shorter and more current-facing than `ARCHITECTURE.md`.

## Repo And Remote

- Local repo: `/home/warren/Documents/Code/ForgeandFable/ForgeAndFable`
- Main branch: `main`
- GitHub remote:
  - Fetch: `https://github.com/warrent9030-maker/ForgeAndFable.git`
  - Push: `https://github.com/warrent9030-maker/ForgeAndFable.git`
- Current app id:
  - Release: `com.forgeandfable`
  - Debug: `com.forgeandfable.debug`
- Existing docs:
  - `ARCHITECTURE.md` has the older broad architecture overview.
  - `BUILD.md` has build/install notes.
  - `TODO.md` tracks longer-term feature work.

## Build, Test, Release

- Preferred local Java:
  - `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64`
- Common commands:
  - Compile: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:compileDebugKotlin`
  - Unit tests: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest`
  - Debug APK: `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:assembleDebug`
- Debug APK output:
  - `app/build/outputs/apk/debug/app-debug.apk`
- CI:
  - Workflow: `.github/workflows/build.yml`
  - Triggers on pushes to `main` and `dev`, PRs to `main`, and manual workflow dispatch.
  - On `main` pushes, CI builds a debug APK and creates a GitHub Release.
  - Release tag format: `v0.1.0-alpha.YYYYMMDD.<github_run_number>`
  - Release body includes the pushed commit message.

## App Shape

- Android app built with Kotlin, Jetpack Compose, Room, Hilt, Retrofit/OkHttp, Media3, WorkManager, and AndroidX Security Crypto.
- Entry points:
  - `app/src/main/java/com/forgeandfable/ForgeAndFableApp.kt`: `@HiltAndroidApp`.
  - `app/src/main/java/com/forgeandfable/MainActivity.kt`: single-activity Compose host, bottom nav, shared mini-player.
- Navigation:
  - `ui/navigation/AppNavigation.kt`
  - Routes: `home`, `discover`, `sources`, `stats`, `settings`, `search`, `player`, `torbox_queue`, `reader/{itemId}`, `bookdetail/{itemId}`.
- Theme and shared UI:
  - `ui/theme/`: dark editorial palette, typography, shapes.
  - `ui/components/`: shared components including bottom nav, cover image, mini-player, cards.

## Main Feature Areas

- Library/Home:
  - `ui/screens/home/LibraryScreen.kt`
  - `ui/screens/home/LibraryViewModel.kt`
  - Shows local library, grouped audiobook series, and Debrid Inbox rows.
- Book detail:
  - `ui/screens/detail/BookDetailScreen.kt`
  - `ui/screens/detail/BookDetailViewModel.kt`
  - `ui/screens/detail/DownloadSourcePolicy.kt`
  - Handles metadata editing, detail control panel, source listing, add/download actions, and provider routing.
- Discover/search:
  - `ui/screens/discover/DiscoverViewModel.kt`
  - `ui/screens/search/SearchViewModel.kt`
  - Uses Audible/OpenLibrary/Google Books/custom scrapers and dedup/ranking helpers.
- Sources:
  - `ui/screens/sources/SourcesScreen.kt`
  - `ui/screens/sources/SourcesViewModel.kt`
  - Manages scraper configs and source health.
- Settings:
  - `ui/screens/settings/SettingsScreen.kt`
  - `ui/screens/settings/SettingsViewModel.kt`
  - Stores provider enablement, playback speed, resume rewind, font settings, and mobile-data download setting.
- Playback:
  - `domain/player/ForgePlayerManager.kt`
  - `domain/player/PlaybackService.kt`
  - `domain/player/PlaybackProgressTracker.kt`
  - `ui/screens/player/PlayerScreen.kt`
- Reader:
  - `ui/screens/reader/ReaderScreen.kt`
  - `ui/screens/reader/ReaderViewModel.kt`
  - Current reader work is still relatively early; see `TODO.md`.

## Data Layer

- Database:
  - `data/local/AppDatabase.kt`
  - Name: `forge_and_fable.db`
- Version: `20`
  - Registered migrations: `1_2` through `19_20`; the current DI builder registers every migration explicitly.
- Main entities:
  - `LibraryItemEntity`: books/audiobooks, source identity, local/download metadata, TorBox IDs, Real-Debrid IDs, audio parts.
  - `ProgressEntity`: reader/playback progress.
  - `ScraperConfigEntity`: custom scraper configs.
  - `UserSettingsEntity`: provider enablement and app preferences.
  - `PlaybackSpeedOverrideEntity`: per-item playback speed overrides.
- Important DAOs:
  - `LibraryItemDao`, `ProgressDao`, `ScraperConfigDao`, `UserSettingsDao`, `PlaybackSpeedOverrideDao`.
- Repositories:
  - `LibraryRepository`: library and progress source of truth.
  - `TorBoxRepository`: TorBox API plus remote item mapping.
  - `RealDebridRepository`: Real-Debrid torrents, unrestrict, and mapping.
  - `AudibleRepository`, `OpenLibraryRepository`, `GoogleBooksRepository`: discovery metadata.
  - `ScraperConfigRepository`: custom scraper config persistence.

## Remote APIs, Tokens, And Providers

- DI wiring: `di/AppModule.kt`
- Base URLs:
  - TorBox: `https://api.torbox.app/v1/api/`
  - Real-Debrid: `https://api.real-debrid.com/rest/1.0/`
- Public metadata APIs:
  - Audible via `AudibleApi`
  - OpenLibrary via `OpenLibraryApi`
  - Google Books via `GoogleBooksApi`
- Token storage:
  - Production token provider: `data/remote/auth/EncryptedTokenProvider.kt`
  - Uses AndroidX `EncryptedSharedPreferences`.
  - TorBox prefs file: `forge_torbox_secure`
  - Real-Debrid prefs file: `forge_real_debrid_secure`
  - TorBox key: `torbox_api_token`
  - Real-Debrid key: `real_debrid_api_token`
- Auth:
  - `TokenInterceptor` injects `Authorization: Bearer <token>` unless the request already has Authorization.
  - Separate OkHttp clients are provided for public APIs, TorBox, and Real-Debrid.
- Provider rule as of 2026-06-01:
  - Settings allow only one active download provider at a time.
  - Turning on TorBox disables Real-Debrid.
  - Turning on Real-Debrid disables TorBox.
  - If both were persisted as enabled, `SettingsViewModel` normalizes to TorBox enabled and Real-Debrid disabled.
  - Tokens stay stored independently even when a provider is disabled for downloads.
  - Debrid Inbox may list items from any provider with a saved token, even if that provider is not active for downloads.

## Download And Debrid Behavior

- Book-detail source buttons:
  - Actionable unsaved source items use the neutral label `Add & Download`.
  - State labels like `Waiting`, `Downloading`, `Resume`, `Retry`, `Ready`, and `Unavailable` are still state-specific.
  - Actual tap routing goes through the single active download provider.
- Debrid Inbox:
  - In `LibraryViewModel` / `LibraryScreen`.
  - Row button text is `Add & Download` before adding and `Added` after.
  - Can combine TorBox and Real-Debrid inbox candidates if both tokens exist.
- Local download:
  - `data/download/AppStorageDownloader.kt`
  - `data/download/DownloadNetworkPolicy.kt`
  - `data/download/AutoDownloadPolicy.kt`
  - Mobile-data download behavior is controlled by `UserSettingsEntity.allowMobileDataDownloads`.
- Recent UI note:
  - The book-detail center download/play control uses a custom Canvas progress ring in `BookDetailScreen.kt` to avoid the Material3 circular indicator looking clipped.

## Custom Scraper System

- Contract and parsing:
  - `domain/scraper/ScraperConfigContract.kt`
  - `domain/scraper/JsonScraperParser.kt`
  - `domain/scraper/ScraperConfigImporter.kt`
- Runtime:
  - `domain/scraper/ScraperEngine.kt`
  - Fetches configured endpoints and maps response data to `LibraryItemEntity`.
- Sources UI stores configs through `ScraperConfigRepository`.

## Tests Worth Running

- Full unit suite:
  - `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest`
- Focused areas:
  - Download/provider labels: `DownloadSourcePolicyTest`
  - Provider mutual exclusivity: `DebridDownloadProviderSelectionTest`
  - Real-Debrid mapping: `RealDebridRepositoryTest`
  - TorBox API/repository/model behavior: `TorBoxApiTest`, `TorBoxRepositoryTest`, `TorBoxModelsTest`
  - Scraper parsing/import/runtime: `JsonScraperParserTest`, `ScraperConfigImporterTest`, `ScraperEngineTest`
  - Discover merging/ranking/dedup: `DiscoverEbookResultMergerTest`, `DiscoverResultDeduperTest`, `DiscoverSearchRankerTest`
  - Playback helpers: `PlaybackUxTest`, `PlaybackSpeedResolverTest`, `ResumeRewindResolverTest`, `Mp4ChapterParserTest`

## Git Workflow Notes For Future Sessions

- Before edits:
  - `git status --short --branch`
  - `git fetch origin` if the user asks to pull/check latest.
- After edits:
  - Run compile and relevant tests.
  - Commit to `main` when the user asks to push.
  - Push with `git push origin main`.
- Main pushes should trigger GitHub Actions to create a new release/APK, but check GitHub Actions/Releases if the user asks whether the new release exists.
- Recent commits at time this file was written:
  - `85a2422 fix: prevent detail download ring clipping`
  - `8132ee4 fix: make debrid downloads provider neutral`
  - `bad80a4 fix: keep source files visible for debrid downloads`
