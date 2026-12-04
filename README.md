# Forge & Fable

Forge & Fable is a local-first Android audiobook and ebook library. Your library data, reading and listening progress, settings, collections, and history live on your device. There is no Forge & Fable account, no subscription, no advertising, and no analytics or telemetry.

> **Status:** the original maintainer is stepping back from active development and opening the project up. Contributions and new maintainers are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## Features

### Audiobooks

- Play local audiobooks or stream them through TorBox or Real-Debrid using your own account with those providers.
- Chapters, resume position, playback speed, per-book speed memory, bookmarks, sleep timers, and background playback.
- Volume boost, skip silence, spoken-word equalizer, and loudness normalization.
- Home-screen widget, Android Auto support, and media controls on headphones and the lock screen.
- Listening statistics, including time-of-day listening patterns.

### Ebooks

- Read EPUB, MOBI, PDF, and DRM-free AZW3 files.
- Page themes (including Light and Sepia), margins, line spacing, and night mode for PDFs.
- Highlights with notes and Markdown export, contents, in-book search, and Read Aloud using the device text-to-speech engine.
- Tap-to-hide controls and page turns from screen edges or volume keys.

### Library

- Search, filters, collections, and metadata editing with covers.
- Import books with "Open with" and "Share to" from Files, Drive, or a browser download.
- Discover metadata from Audible catalogue endpoints, Open Library, and Google Books.
- Add custom JSON scraper and API sources, with credentials stored encrypted. OPDS catalogues are supported.
- Send supported downloaded ebooks to Kindle through your chosen email application.

### Privacy and backups

- Library records are copied automatically into the device's own backup, and a new phone offers to restore them on its empty shelf. Book files are not part of that copy.
- Manual backups contain the same records, but intentionally omit filesystem paths, provider credentials, transient provider and CDN URLs, and scraper secrets. Restored authenticated scraper definitions need their credential entered again.
- TorBox and Real-Debrid credentials are kept in Android Keystore-backed encrypted preferences, never in the database. See [docs/privacy-policy.md](docs/privacy-policy.md) for the full picture.

## Build and test

Requirements: JDK 17, Android SDK Platform 37.0, and Git. An Android device or emulator is needed for instrumentation tests.

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:lintDebug --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. The full local check, including unit tests, lint, debug and unsigned release builds, and Room migration tests on a running API 35+ device or emulator, is:

```bash
./scripts/local-check.sh
```

See [BUILD.md](BUILD.md) for the full commands, Windows setup, and Play upload signing. Release builds need an explicit version and the upload key, which lives outside the repo; see `keystore.properties.example`. Never commit an upload keystore or real passwords.

## Documentation

- [PROJECT_MAP.md](PROJECT_MAP.md) - authoritative current architecture and source orientation. Read this first.
- [BUILD.md](BUILD.md) - reproducible local and CI commands.
- [CONTRIBUTING.md](CONTRIBUTING.md) - how to contribute.
- [docs/privacy-policy.md](docs/privacy-policy.md) - current data and privacy behaviour.
- [docs/provider-outages.md](docs/provider-outages.md) - support and incident handling when TorBox, Real-Debrid, catalogues, or scrapers are down.
- [docs/CHANGELOG.md](docs/CHANGELOG.md) - what changed, newest first.
- [TODO.md](TODO.md) - genuinely deferred work.
- [docs/archive/](docs/archive/) - historical audits, plans, and working notes. These describe superseded designs; do not use them as the architecture source of truth.

Tests use local fixtures and mocks. They do not require live scraper sites or paid provider accounts.

## Contributing

Pull requests are welcome. Please read [CONTRIBUTING.md](CONTRIBUTING.md) first: it covers the local check, the boundaries that keep the app local-first, and the Room migration rules.

## Security

If you find a security issue, please report it privately through a GitHub security advisory rather than opening a public issue. See [SECURITY.md](SECURITY.md).

## License

Forge & Fable is released under the MIT License. See [LICENSE](LICENSE).
