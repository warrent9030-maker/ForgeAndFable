# Forge & Fable deferred work

This file lists work that is genuinely not complete. Implemented features belong in the current source map and changelog, not in this list.

## Validation and operations

- Add broader device coverage for Media3 service restoration, WorkManager recovery, FileProvider sharing, and reader flows.
- `NotificationActionsInstrumentedTest` (playback and download notification actions) is manual-run only on a disposable API 33+ device: it disables Wi-Fi/data and drives the real Hilt database and queue receiver, so it is not wired into `.github/workflows/build.yml`.
- Production signing: the build now refuses an unsigned or already-used release artifact (`validateReleaseInputs`, `verifyReleaseBundle`, `release/shipped-version-code.txt`). What remains is on the upload machine, not in the repository: keep the upload keystore outside the repo, set `FORGE_RELEASE_STORE_FILE`, `FORGE_RELEASE_STORE_PASSWORD`, `FORGE_RELEASE_KEY_ALIAS` and `FORGE_RELEASE_KEY_PASSWORD` (or `keystore.properties`), enrol Play App Signing on the first Console upload, and raise `release/shipped-version-code.txt` after each upload. See BUILD.md, "Play upload signing". CI still publishes only the debug alpha build.

## Boundaries

Do not add a Forge & Fable account backend, analytics, telemetry, or a server-side credential store as a shortcut. The app remains local-first and optional third-party integrations remain explicit.
