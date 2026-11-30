# Forge & Fable

Forge & Fable is a local-first Android audiobook and ebook library. Library data, reading/listening progress, settings, collections, and history live on the device. Optional catalogue, scraper, TorBox, and Real-Debrid integrations make network requests only when the related feature is used.

## Features

- Discover metadata from Audible catalogue endpoints, Open Library, and Google Books.
- Add custom JSON scraper/API sources with HTTPS validation and encrypted credentials.
- Stream audiobooks or download through TorBox or Real-Debrid, with foreground progress, cancellation, bounded retry, restart recovery, and multipart resume.
- Play local or resolved audiobooks with chapters, resume position, speed controls, bookmarks, sleep timers, background playback, and media controls.
- Read EPUB, MOBI, and PDF files; organise the library with search, filters, collections, imports, and metadata editing.
- Send supported downloaded ebooks to Kindle through the user’s chosen email application.

Your library records — titles, reading and listening positions, collections, bookmarks and settings — are copied automatically into your device's own backup, and a new phone offers to restore them on its empty shelf. Book files are not part of that copy.

Manual backups contain the same records, but intentionally omit filesystem paths, provider credentials, transient provider/CDN URLs, and scraper secrets. Restored authenticated scraper definitions require their credential to be entered again.

## Build and test

The project requires JDK 17 and Android SDK Platform 37.0. From the repository root:

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:lintDebug --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
./gradlew :app:lintRelease :app:assembleRelease :app:minifyReleaseWithR8 --no-daemon --console=plain
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Release builds are minified. Play uploads need a signed Android App Bundle; see [BUILD.md](BUILD.md) for unsigned CI artifacts versus local upload-key signing.

## Documentation

- [PROJECT_MAP.md](PROJECT_MAP.md) — authoritative current architecture and source orientation.
- [BUILD.md](BUILD.md) — reproducible local and CI commands.
- [docs/privacy-policy.md](docs/privacy-policy.md) — current data and privacy behaviour.
- [docs/provider-outages.md](docs/provider-outages.md) — support/incident handling when TorBox, Real-Debrid, catalogues, or scrapers are down.
- [TODO.md](TODO.md) — genuinely deferred work.
- [CODEX_AUDIT.md](CODEX_AUDIT.md) — dated historical audit; do not use it as the architecture source of truth.
- [ARCHITECTURE.md](ARCHITECTURE.md) — broad reference with historical sections; current details are maintained in `PROJECT_MAP.md`.

Tests use local fixtures and mocks; they do not require live scraper sites or paid provider accounts.
