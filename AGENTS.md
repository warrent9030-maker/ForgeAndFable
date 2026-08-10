# ForgeAndFable — Agent Guide

Local-first Android audiobook + e-reader app (Jetpack Compose, Room, Hilt, Retrofit).

For deep design notes (schemas, scraper contract, data flows), see `ARCHITECTURE.md` — read it only when the task needs that depth.

---

## Where things live

Root source: `app/src/main/java/com/forgeandfable/`

| Area | Path | Start here |
|------|------|------------|
| App entry / Hilt | `.` | `ForgeAndFableApp.kt`, `MainActivity.kt` |
| DI | `di/` | `AppModule.kt` |
| Navigation / routes | `ui/navigation/` | `AppNavigation.kt` (`Routes`) |
| Shared UI | `ui/components/`, `ui/theme/` | `SharedComponents.kt`, `Theme.kt` |
| Room DB | `data/local/` | `AppDatabase.kt`, `dao/`, `entity/` |
| Repos | `data/repository/` | `LibraryRepository.kt` + feature repos |
| Remote APIs | `data/remote/` | `*Api.kt`, `auth/`, `model/` |
| Downloads / storage | `data/download/`, `data/storage/` | `AppStorageDownloader.kt`, `StorageManager.kt` |
| Backup / local import | `data/backup/`, `data/import/` | `BackupExportUseCase.kt`, `LocalFileImporter.kt` |
| Scrapers | `domain/scraper/` | `ScraperEngine.kt`, `ScraperConfigContract.kt` |
| Playback | `domain/player/` | `PlaybackService.kt`, `ForgePlayerManager.kt` |
| Reader formats | `domain/epub/`, `domain/pdf/`, `domain/mobi/` | matching parsers |
| Kindle / bulk export | `domain/export/` | `KindleExportWorker.kt`, `CreateBulkExportUseCase.kt` |
| Sync / download workers | `domain/sync/`, `domain/download/` | `SyncWorker.kt`, `DebridDownloadRetryWorker.kt` |
| Domain models | `domain/model/` | `LibraryItem.kt`, `Progress.kt`, etc. |

### Screens → files

Each screen lives under `ui/screens/<feature>/` as `*Screen.kt` + `*ViewModel.kt` (when present).

| Feature | Package | Notes |
|---------|---------|--------|
| Library (home tab) | `home/` | `LibraryScreen` / `LibraryViewModel` |
| Discover | `discover/` | Catalog browse + ranking helpers |
| Sources | `sources/` | Provider / scraper management |
| Stats | `stats/` | |
| Settings | `settings/` | |
| Search | `search/` | |
| Book detail / sources list | `detail/` | Download source policy, dedupe, trust |
| Reader | `reader/` | EPUB/PDF/MOBI reading UI |
| Player | `player/` | UI; engine is `domain/player/` |
| TorBox queue | `torbox/` | |
| Real-Debrid queue | `realdebrid/` | |
| Kindle export UI | `kindle/` | Sheets/cards; logic in `domain/export/` |
| Onboarding | `onboarding/` | |

### Task → first files

| Working on… | Open first |
|-------------|------------|
| Nav / bottom tabs | `ui/navigation/AppNavigation.kt` |
| Library list / collections | `ui/screens/home/`, `data/repository/LibraryRepository.kt` |
| Discover / metadata APIs | `ui/screens/discover/`, `data/repository/{OpenLibrary,GoogleBooks,Audible,Genre}Repository.kt` |
| Adding/editing scrapers | `domain/scraper/`, `ui/screens/sources/`, `data/repository/ScraperConfigRepository.kt` |
| TorBox | `data/remote/TorBoxApi.kt`, `data/repository/TorBoxRepository.kt`, `ui/screens/torbox/` |
| Real-Debrid | `data/remote/RealDebridApi.kt`, `data/repository/RealDebridRepository.kt`, `ui/screens/realdebrid/` |
| Downloads | `data/download/`, `domain/download/` |
| Audio playback | `domain/player/`, `ui/screens/player/` |
| Reading / formats | `ui/screens/reader/`, `domain/epub|pdf|mobi/` |
| Bookmarks / progress | `data/repository/LibraryRepository.kt`, `data/local/dao/{Bookmark,Progress}Dao.kt` |
| Backup / restore | `data/backup/` |
| Local file import | `data/import/` |
| Kindle send | `domain/export/`, `ui/screens/kindle/` |
| Schema / migrations | `data/local/AppDatabase.kt`, `data/local/entity/` |
| Tests | `app/src/test/java/com/forgeandfable/` (mirrors main packages) |

**Agent tip:** Prefer `@`-attaching the row above over repo-wide search. Do not load all of `ARCHITECTURE.md` unless the task needs contracts or flows.

**Scoped rules** (auto-applied when matching files are in play): `.cursor/rules/scrapers.mdc`, `player-download.mdc`, `room-db.mdc`.

---

# Build Guide

## Environment Requirements

- **JDK 17** is required. JDK 21 is installed but only has JRE (missing `jlink`), so builds must use JDK 17:
  ```
  JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew <task>
  ```

## Version Code

- GitHub Actions CI uses `github.run_number` as `versionCode` via `-PversionCode=<number>`
- Check latest release run number before building locally:
  ```
  gh release list --repo warrent9030-maker/ForgeAndFable --limit 5
  ```
- Version codes are in the release tag format: `v0.1.0-alpha.YYYYMMDD.<run_number>`
- Always build with a version code **higher** than the latest release so the APK can update existing installs:
  ```
  JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug -PversionCode=<next_number>
  ```

## Signing

- **Debug keystore**: `app/keystores/forgeandfable-debug.jks` (committed to repo)
  - Password: `forgeandfable`
  - Key alias: `forgeandfable-debug`
- **No release keystore** exists. All GitHub releases ship debug APKs.
- Debug builds have `applicationIdSuffix = ".debug"` → application ID is `com.forgeandfable.debug`

## Building APKs

**Debug APK** (signed, installable):
```
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug -PversionCode=<number>
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

**Release APK** (unsigned, needs manual signing):
```
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleRelease -PversionCode=<number>
```
Output: `app/build/outputs/apk/release/app-release-unsigned.apk`

Sign with:
```
~/Android/Sdk/build-tools/34.0.0/apksigner sign \
  --ks app/keystores/forgeandfable-debug.jks \
  --ks-pass pass:forgeandfable \
  --key-pass pass:forgeandfable \
  --ks-key-alias forgeandfable-debug \
  --out app/build/outputs/apk/release/app-release-signed.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
```

## Installing on Device

```
~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If adb is not connected, transfer the APK to the phone and install manually. If "app not installed" error occurs, it's likely a version code or signing mismatch — uninstall the existing app first.

## CI/CD

- `.github/workflows/build.yml` runs on push to `main` and `dev`
- Builds debug + release APKs, runs lint/check/tests, OSV dependency scan
- On `main` pushes: creates GitHub Release with the debug APK
