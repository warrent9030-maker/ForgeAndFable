# Contributing to Forge & Fable

Thanks for helping out. Forge & Fable is a local-first Android audiobook and ebook library, and the boundaries below are what keep it that way.

## Getting started

Requirements: JDK 17, Android SDK Platform 37.0, and Git. An Android device or emulator is needed for instrumentation tests. See [BUILD.md](BUILD.md) for the full setup, including Windows.

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:lintDebug --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
```

## Before you open a pull request

Run the local check. It runs whitespace checks, the unit suite, lint, debug and unsigned release builds, and Room migration tests on a running API 35+ device or emulator:

```bash
./scripts/local-check.sh
```

If no device is attached, `./scripts/local-check.sh --skip-emulator-if-unavailable` runs a partial check. A partial run is not a full merge-gate pass.

GitHub Actions (`.github/workflows/build.yml`, `semgrep.yml`) are manual-only and do not enforce the gate.

## Read first

- [PROJECT_MAP.md](PROJECT_MAP.md) is the authoritative current architecture, schema, data flow, security boundary, and test orientation. Read it before older audits or broad design notes.
- [BUILD.md](BUILD.md) is authoritative for local and CI build commands.
- [docs/privacy-policy.md](docs/privacy-policy.md) describes current data handling.
- [docs/provider-outages.md](docs/provider-outages.md) is the support playbook for TorBox, Real-Debrid, catalogue, and scraper failures.
- [AGENTS.md](AGENTS.md) is the agent and contributor guide for where things live.
- Historical records live in [docs/archive/](docs/archive/). They must not override `PROJECT_MAP.md` or current source code.

## Boundaries

These are non-negotiable for this project:

- Keep the app local-first. Do not add a Forge & Fable account backend, analytics, telemetry, or a server-side credential store.
- Use JDK 17.
- Room is schema version 30. Add and register named migrations, keep `AppDatabase.VERSION` in step with the `@Database` version, update exported schemas, and extend `AppDatabaseMigrationTest.kt`. Never add destructive fallback.
- Persist durable provider identities and file IDs. TorBox and Real-Debrid resolved URLs and multipart `downloadUrl` values are transient and must not be stored as durable state.
- Manual backups must pass through `BackupSanitizer`. They omit credentials, signed provider URLs, multipart download URLs, and local filesystem paths.
- Scraper API-key, bearer, and basic credentials belong in the Keystore-backed `EncryptedScraperSecretStore`, not in config JSON. Legacy inline credentials must migrate or fail closed for re-entry.
- Never log, hardcode, or include real credentials. Redact provider errors and query credentials.
- Release playback requires HTTPS for remote streams. Debug-only cleartext is limited to loopback and emulator hosts.
- FileProvider sharing is limited to managed `downloads/` and `imports/` paths.

## Release signing

Release builds need an explicit version and the upload key, which lives outside the repo. See `keystore.properties.example` and [BUILD.md](BUILD.md), "Play upload signing". Never commit the upload keystore or real passwords. The debug keystore in `app/keystores/` is deliberately committed so contributors and CI sign debug builds identically, and must never be reused for a Play upload.

## Tests

Tests use local fixtures and mocks. They do not require live scraper sites or paid provider accounts. If you change behaviour, add or update the tests that cover it, and keep the local check green.
