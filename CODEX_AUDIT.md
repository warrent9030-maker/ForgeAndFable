# Forge & Fable end-to-end audit

Updated: 2026-07-27

## Current architecture summary

Forge & Fable is a local-first Android app written in Kotlin with Jetpack Compose. A single activity hosts Compose navigation and shared playback UI. Hilt wires repositories and workers. Room schema version 20 is the durable source of truth for library items, metadata, chapters, collections, bookmarks, listening sessions, settings, and export jobs. Retrofit/OkHttp integrations cover TorBox, Real-Debrid, Audible, Open Library, Google Books, and custom JSON scrapers. WorkManager resumes scraper sync and debrid downloads after the UI or process goes away. Media3/ExoPlayer provides audiobook playback, resume position, chapters, speed controls, sleep timers, bookmarks, background playback, and media controls. Provider tokens are stored with Android encrypted preferences; Room is used for library and app state rather than secrets.

## Existing feature and data-flow inventory

- **Library:** reactive Room-backed grid, search, filters, collections/shelves, series grouping, bulk actions, import/export, metadata editing, covers, empty/loading/error states, duplicate handling, and safe removal confirmation.
- **Book details:** title/author/description/series/cover metadata, chapter count, local-media actions, source search, source trust labels, provider routing, download status, progress, retry, and error presentation.
- **Discovery/acquisition:** Audible/Open Library/Google Books metadata, ranking, deduplication, partial-result handling, custom scraper configuration/import, TorBox and Real-Debrid source flows, grouped multi-file audiobooks, readiness polling, and durable background retry.
- **Downloads:** foreground WorkManager execution, progress/speed/ETA notifications, cancellation from the notification shade, transient retry budget, mobile-data preference, startup recovery, safe filenames, temporary-file cleanup, non-empty-file validation, and collision-safe final commits.
- **Playback:** Media3/ExoPlayer, persisted playback position and completion state, chapter parsing/persistence/navigation, per-book speed overrides, skip controls, bookmarks, sleep timers, background/media controls, listening sessions, and mini-player.
- **Reader and supporting systems:** EPUB/PDF/MOBI readers, Room migrations through version 20, encrypted token storage, validated backup/import, storage rescan/cleanup, stats, Kindle export, and provider/source health screens.
- **PDF reading:** image-heavy pages retain full-bleed artwork, safely trim provable white scan margins, and support bounded zoom/pan with an immediate fit-to-page reset.

## Baseline verification before implementation

The clean `main` commit passed the baseline checks recorded before this work:

- `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest --no-daemon` — 456 tests, 0 failures.
- `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:compileDebugKotlin --no-daemon` — passed.
- `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:lintDebug --no-daemon` — no issues.

## Product-gap findings and prioritisation

### Critical

- A real Pixel 9 transfer reproduced a multipart reliability defect: TorBox creation, readiness, URL resolution, and many CDN file downloads succeeded, but one later interruption caused every completed chapter from that attempt to be deleted. The retry therefore restarted the audiobook instead of continuing.
- Debug HTTP logs exposed the TorBox `token` query parameter used by `requestdl`.

### High

- Direct writes to the final download path allowed cancellation, process death, or a failed retry to leave a playable-looking partial file and could overwrite an existing completed title.
- Removing a library row did not clean up app-managed single-file or multipart downloads, while cleanup must not touch imported/user-owned paths.
- Book-detail acquisition exposed too many raw scraper results even though ranking and trust scoring already existed; users had no simple best-version default.
- Recovery had no single temporary-file contract or startup cleanup boundary before a download could be considered complete.

### Medium

- Connectivity checked `NET_CAPABILITY_INTERNET` without `NET_CAPABILITY_VALIDATED`, so captive portals and merely-connected transports could begin automatic work.
- Instrumentation coverage for the real Media3 service, Room-on-device flows, and WorkManager scheduling is unavailable in this environment.
- Large illustrated PDFs previously showed the full landscape scan canvas with no quick zoom reset, making portrait artwork and text unnecessarily small on a phone.
- Source metadata does not yet model narrator, language, bitrate, and edition completeness as first-class fields.
- Remote scraper URL import still needs preview, timeout, and SSRF-safe fetching.

### Low

- Source cards could show richer structured quality signals when providers supply them.
- A broader manual metadata editor for narrator, language, release date, and artwork selection would improve curation.
- Full queue-level pause/resume controls and richer notification actions would be useful future polish; cancellation and durable retry are present today.

## Prioritised recommendations

1. **High — safe download commit:** stream into a unique `.part` file, reject empty responses, clean failed transfers, atomically commit, and never overwrite a completed file. **Implemented.**
2. **High — recommendation-first acquisition:** promote one sufficiently confident downloadable result, explain the match, and collapse the remaining deduplicated results behind an advanced choice. **Implemented.**
3. **High — stronger network gating:** require validated internet before automatic work while retaining explicit mobile-data confirmation. **Implemented.**
4. **Critical — resumable multipart transfers:** persist every completed part, validate saved app-owned files, and download only missing parts after a provider/network failure or restart. **Implemented.**
5. **Critical — credential-safe HTTP logging:** redact provider query credentials as well as authorization headers. **Implemented.**
6. **Medium — integration coverage:** add device tests for Room migration chains, WorkManager recovery, notification actions, and Media3 progress persistence. **Partially completed; broader instrumentation deferred.**
7. **Medium — acquisition metadata:** model narrator/language/bitrate/edition completeness and use them in matching. **Deferred.**
8. **Low — remote scraper preview/import:** fetch with bounded timeout, validate, preview, and persist only after user review. **Deferred.**

## Features selected and implemented in this work

### 1. Collision-safe, validated downloads

`AppStorageDownloader` now writes every attempt to a unique hidden sibling `.part` file. Empty responses fail. Failed, cancelled, interrupted, and failed-commit paths remove the temporary file. Successful content is validated as non-empty and moved into app storage without replacing an existing file; concurrent same-name transfers receive deterministic numeric suffixes. Active transfers are protected from startup cleanup. `cleanUpIncompleteDownloads()` removes only stale hidden partials on cold start.

### 2. Ownership-scoped library cleanup

Single and bulk library removal now collect single-file and multipart paths, canonicalise them, and delete only regular files inside the app’s internal `filesDir/downloads` root. Imported files outside that root, path traversal attempts, and unrelated files remain untouched.

### 3. Recommendation-first source UX

Book details now promote one provider-downloadable candidate at medium confidence or above. The card shows confidence, source, and match reasons, with a clear primary action. Alternatives remain available via **Choose another version**, with per-provider deduplication and low-confidence warnings preserved. If confidence is too low, no silent recommendation is made and the advanced results remain visible.

### 4. Validated network gating and startup recovery

Automatic download work requires both internet and Android’s validated capability. Explicit mobile-data confirmation remains available. Application startup cleans stale `.part` files and re-enqueues durable debrid recovery work using the saved mobile-data preference.

### 5. Resumable multipart downloads

TorBox and Real-Debrid grouped audiobook paths now persist `localPath` after every completed part. On retry or process recovery, saved paths are accepted only when they point to a non-empty regular file inside the app-managed downloads directory. Valid parts are skipped; missing or invalid parts receive a newly resolved provider/CDN URL. Partial work is preserved on network/provider failure and removed only for explicit cancellation or book deletion. `localFilePath`, `localPartPaths`, and `DOWNLOADED` are written only after all parts are valid.

### 6. Credential-safe network diagnostics

Debug HTTP logging now redacts TorBox/API token query parameters and bearer authorization values. Logging remains at BASIC level so response codes and timings are still useful without exposing credentials.

### 7. Media-type-safe provider selection

Provider contents and recommended source cards are now reconciled against the requested library media type before any automatic selection. An audiobook request accepts audio files only, groups multiple audio chapters while ignoring supplemental PDFs, and refuses a PDF-only result with a clear **Choose another version** message. A persisted file selection cannot override this compatibility check during recovery.

### 8. Illustrated PDF rendering

The PDF renderer now trims only margins whose four corners are provably near-white; dark and full-bleed artwork is left untouched. Pixel inspection is performed in one bulk read, and a superseded full-page bitmap is recycled after cropping. The reader adds bounded pinch/pan, double-tap zoom, and a visible **Fit page** action. This specifically addresses landscape scan canvases that contain much smaller portrait pages or artwork.

## Tests added or updated

- `AppStorageDownloaderTest`: successful transfer, empty-body rejection, cancellation cleanup, HTTP failure cleanup/redaction, sequential and overlapping collisions, startup partial cleanup, and active-transfer protection.
- `DownloadFilePolicyTest`: filename sanitisation, reserved path-component rejection, collision suffixing, and non-empty validation.
- `DownloadNetworkCapabilityPolicyTest`: validated/internet capability matrix.
- `ManagedDownloadCleanupTest`: single/multipart deletion and rollback, imported-file preservation, and traversal protection.
- `MultipartDownloadResumePolicyTest`: completed managed parts are reused; invalid/outside paths are rejected for re-download.
- `SafeHttpLoggerTest`: provider query tokens and bearer credentials never appear in output.
- `DownloadContentSelectionPolicyTest`: PDF-only audiobook mismatch, mixed PDF/audio grouping, and stale incompatible selection recovery.
- `SourceRecommendationPolicyTest`: best downloadable candidate, low-confidence handling, provider availability, and cross-media recommendation rejection.
- `PdfContentCropPolicyTest`: white scan-margin trimming plus preservation of blank and full-bleed pages.
- Existing migration, scraper, library, download-policy, playback, chapter, progress, backup, and repository tests remain enabled and passing.

## Final verification

Final debug verification was run with the combined Gradle matrix below; XML, lint, and artifact results were read after completion.

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew \
  :app:testDebugUnitTest \
  :app:lintDebug \
  :app:assembleDebug \
  -PversionCode=236 \
  --no-daemon --console=plain
```

The closing verification matrix is recorded from the final source below.

- Debug unit tests: 487 tests, 0 failures, 0 errors, 0 skipped.
- Release unit tests: 487 tests, 0 failures, 0 errors, 0 skipped.
- Lint report: no errors or warnings (`app/build/reports/lint-results-debug.txt`).
- Kotlin compilation/type-check: passed as part of debug/release compilation and test compilation.
- Debug APK (version code 236): `app/build/outputs/apk/debug/app-debug.apk` (28,557,903 bytes; SHA-256 `d3b93b143a0ff9db65080cbae5e8f96fae92a7b4af111842e19e28fc3bb495dd`).
- Unsigned minified release APK (version code 236): `app/build/outputs/apk/release/app-release-unsigned.apk` (6,986,936 bytes; SHA-256 `19e0f6da3ff9f8492ae8775888e6cb477ae5cc4bf6c75c52e64d6d4ea431db26`).
- No formatter task is configured in this Gradle project; `git diff --check` is the repository whitespace check.

## Manual validation status

Version code 235 was installed over the existing debug app on a Pixel 9 (Android API 36) by wireless ADB without clearing user data. Package/version verification passed, the main activity became the resumed activity, and the process remained alive with no fatal exception after launch. The reported ebook is a valid 154 MB, 200-page illustrated PDF; representative pages render correctly with Poppler, confirming the source file is not corrupt. Version 236 contains the PDF-reader improvements and is awaiting the next live wireless-ADB endpoint for on-device comparison.

## Acceptance criteria

- Existing architecture remains intact; no database migration was needed.
- A download is not considered complete until a non-empty final file has been safely committed with a non-replacing move.
- Failed/cancelled transfers do not leave `.part` files or overwrite an existing completed file.
- Book details show one clear recommended source only when confidence is sufficient, explain why it was selected, and preserve advanced alternatives.
- Offline/captive-portal conditions do not begin automatic downloads; explicit mobile-data confirmation remains available.
- Unit tests, lint, compilation, release/debug packaging, and documentation checks pass on the final source.

## Remaining known issues and deferred work

1. Device/instrumentation coverage for Media3, WorkManager, notification actions, and Room migration execution remains outstanding until an Android test target is available.
2. Pause/resume is represented by durable queue state and retry/recovery; a dedicated user-visible pause control is not yet a separate persisted status.
3. Narrator/language/bitrate/edition completeness need provider-model and likely Room migration work.
4. Remote scraper URL import needs a bounded, SSRF-safe review flow.
5. The reader and broader manual metadata/artwork editor remain less mature than the audiobook playback path.
