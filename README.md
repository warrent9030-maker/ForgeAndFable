# Forge & Fable

Forge & Fable is a local-first Android audiobook and ebook library. It combines Audible-style discovery and playback with user-controlled local files, custom scraper sources, and optional TorBox or Real-Debrid acquisition.

## Highlights

- Browse and search audiobook/ebook metadata from public catalogues.
- Search custom source providers from a book-detail page.
- See one confidence-ranked recommended version first, with the reason it matched; use **Choose another version** to inspect advanced alternatives.
- Download through one configured debrid provider, with progress, cancellation, automatic retry, notifications, app-restart recovery, and resumable multi-file audiobooks.
- Downloads are written to hidden temporary files, validated as non-empty, then committed without overwriting an existing completed file.
- Play local audiobooks with resume position, chapters, speed controls, bookmarks, sleep timers, background playback, and media controls.
- Read EPUB, MOBI, and PDF ebooks; illustrated PDFs support safe scan-margin trimming, pinch/pan, double-tap zoom, and fit-to-page reset.
- Organise books using search, filters, collections, metadata editing, bulk actions, import, and export.

## Build and test

The project requires JDK 17 and Android SDK 36. From the repository root:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:lintDebug
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. See [BUILD.md](BUILD.md) for signing, version-code, CI, and device-install details.

## First run

1. Launch the app and grant notification permission if you want background download progress.
2. Add a TorBox API token or Real-Debrid token in Settings, then enable one download provider.
3. Add or validate custom scrapers in Sources if you want acquisition results beyond metadata catalogues.
4. Search in Discover, open a result, and review the recommended source. Low-confidence matches are never promoted as the default.

Tokens are kept in encrypted shared preferences and are not stored in the Room database. Automatic downloads require Android-validated internet connectivity; mobile data remains opt-in.

## Project documentation

- [docs/AUDIOBOOK_RESEARCH_2026-07-28.md](docs/AUDIOBOOK_RESEARCH_2026-07-28.md) — current product research, prioritisation, and safe scraper-import decisions.
- [CODEX_AUDIT.md](CODEX_AUDIT.md) — current end-to-end product and reliability audit.
- [PROJECT_MAP.md](PROJECT_MAP.md) — concise source-code orientation.
- [ARCHITECTURE.md](ARCHITECTURE.md) — broad architecture and data-flow reference (some historical sections predate newer schema/features).
- [TODO.md](TODO.md) — deferred work.
- [docs/CHANGELOG.md](docs/CHANGELOG.md) — release/change notes.

Automated tests use mocks and local fixtures; they do not depend on live scraper sites or paid APIs.
