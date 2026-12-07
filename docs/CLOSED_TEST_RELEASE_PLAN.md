# Forge & Fable — Closed Test Release Readiness Plan

**Date:** 16 August 2026  
**Audited commit:** `0cbcf3ee` (`main`)  
**Goal:** Get a stable, installable, usable, safe build onto a Google Play closed testing track this week. Optimise for testers who will genuinely use the app, report bugs, and recommend it — not theoretical production perfection.  
**P0 implementation:** done on this branch (signing wiring, privacy-policy Pages source, scraper redirect fail-closed, CI `bundleRelease`). Operator steps (upload keystore, enable Pages, Play Console) remain.

This plan is an audit of the current repository. It is not a rewrite proposal. Items below are classified conservatively: normal technical debt is not P0.

---

## Product intent (locked)

- Permanent **4-week free trial** for new users after public launch.
- **Full functionality** during the trial. Do not add artificial feature gates.
- **$9.99 one-time lifetime** purchase after the trial.
- **Closed testers receive the app for free / lifetime** as early adopters.
- The app stays **local-first**. No accounts, backend, analytics, or telemetry.

Billing/trial is **not implemented** in this codebase. That does **not** block closed testing: testers get the full app at no charge. Play Billing belongs in P1 so it can be proven with the same tester cohort before production, not as a closed-test upload blocker.

---

## Current state (what is already true)

The app is closer to a closed test than a greenfield project. Recent work already covers backup sanitization, credential storage, Room migrations through v28, download recovery, playback HTTPS policy, source-error sanitization, and a green unit-test suite.

| Area | Current truth |
| --- | --- |
| Application ID | `com.forgeandfable` (debug uses `.debug` suffix) |
| Version | `versionName` `0.1.0-alpha`; `versionCode` defaults to `1`, CI uses `github.run_number` |
| SDKs | `minSdk 26`, `targetSdk 36`, `compileSdk 36`, JDK 17 |
| Room | Schema **28**, named migrations `1→2` … `27→28`, no destructive fallback |
| Release build | Minify + resource shrink + R8 enabled; **unsigned** |
| CI | Unit tests, lint, debug APK, release lint/APK/R8, OSV, Gitleaks, API 35 Room migration job |
| GitHub Releases | Dated **debug** APK on `main` pushes, not a Play artifact |
| Billing / trial | Absent |
| Crash reporter | Absent (intentional; local-first, no telemetry) |
| Privacy policy | Markdown in-repo; GitHub Pages not publishing a live URL |
| Tests | 127 unit-test files / ~843 `@Test` methods passing at audit time; 4 instrumentation classes |

Authoritative architecture: `PROJECT_MAP.md`. Build commands: `BUILD.md`. Privacy behaviour: `docs/privacy-policy.md`. `AGENTS.md` still says Room v27 — that is documentation drift, not a schema bug.

---

## P0 — MUST FIX BEFORE CLOSED TEST

Things that can prevent AAB upload, prevent installation, crash, lose data, break core use, create a serious security/privacy hole, make the app unusable for testers, or fail Play submission.

### P0-1. Release AAB is unsigned — Play will reject the upload

- **Problem:** The release build type has no `signingConfig`. `bundleRelease` produces `app-release.aab`, but it is unsigned. Google Play will not accept it.
- **Evidence:** `app/build.gradle.kts` (release block comments that production signing is intentionally not in source); `BUILD.md` (“Release APKs are intentionally unsigned”); `TODO.md` (protected signing workflow still deferred).
- **Why it matters:** Without a signed AAB there is nothing to upload to a closed-testing track.
- **Recommended fix:**
  1. Add an **optional** `signingConfigs.release` that reads store file / passwords / alias from environment variables or an untracked `keystore.properties` file. Do **not** commit a production keystore or passwords.
  2. When those properties are absent, keep today’s unsigned CI behaviour so `assembleRelease` / `bundleRelease` still compile.
  3. Document the exact local/CI commands to produce a Play-signed AAB, plus Play App Signing enrollment on first upload.
  4. Operator action (cannot be done in git): generate an upload keystore offline, store it in a password manager, enrol Play App Signing.
- **Estimated complexity:** Small (Gradle + docs). Operator key generation is outside the repo.
- **Blocks closed testing:** **Yes** (upload).

### P0-2. No public privacy-policy URL

- **Problem:** Play Console requires a publicly reachable HTTPS privacy policy for this app (it stores user library data and optional provider credentials, and uses `INTERNET`). The policy exists only as repository markdown. The docs Jekyll scaffold is not a live site (`https://warrent9030-maker.github.io/ForgeAndFable/privacy-policy` returned 404 at audit time).
- **Evidence:** `docs/privacy-policy.md`; `docs/_config.yml` (Cayman theme only); `docs/_layouts/default.html`; README links to the markdown file, not a URL. A fuller GitHub Pages site already exists on `origin/cursor/website-github-pages-0f45` / `origin/feature/forge-fable-website-improvements` — that is a landing-page project, not required to start closed testing.
- **Why it matters:** Store listing / Data safety cannot be completed without a working policy URL. That blocks creating the closed-test release in Console, even if the AAB is signed.
- **Recommended fix:** Make `docs/privacy-policy.md` a real Jekyll page (front matter + short index). Keep the markdown as source of truth — do not replace it with the unpublished website branch. Operator action: enable GitHub Pages from `/docs` on `main` (or this branch until merge) and paste the HTTPS URL into Play Console. Add a real support contact later; do not invent an email in the policy.
- **Estimated complexity:** Small.
- **Blocks closed testing:** **Yes** (Play Console).

### P0-3. Scraper HTTP client follows redirects without re-validating the target

- **Problem:** Scraper requests validate the first URL for HTTPS + public host (`ScraperRequestPolicy` + `PublicOnlyDns`), but the production OkHttp client still follows redirects. A public HTTPS host that 302s to `http://192.168.x.x` / loopback can bypass the SSRF policy. Provider-JSON import already disables redirects; the engine does not.
- **Evidence:** `ScraperEngine.fetchPage` validates only the built URL; `AppModule.provideScraperEngine` wraps the public client with `PublicOnlyDns()` but does not set `followRedirects(false)`; `SourcesViewModel` import path uses `.followRedirects(false)`. Scraper rule: “Preserve HTTPS/public-host request policy and do not bypass SSRF protections.”
- **Why it matters:** Closed testers are expected to add custom sources. A misconfigured or malicious contract should not be able to reach private/local networks. This is a security-boundary hole, not polish.
- **Recommended fix:** Disable redirects on the scraper client (same as JSON import). If a response is a redirect, fail closed with a clear error. Add a MockWebServer test that a 302 to a private host does not get followed.
- **Estimated complexity:** Small.
- **Blocks closed testing:** **Yes** (serious security for a tester-facing feature).

### P0-4. CI never builds the Play artifact (AAB)

- **Problem:** CI runs `assembleRelease` (unsigned APK) and publishes a **debug** APK to GitHub Releases. Play requires an Android App Bundle. Nobody currently has an automated check that `bundleRelease` succeeds with R8.
- **Evidence:** `.github/workflows/build.yml` Gradle checks and `release-debug` job.
- **Why it matters:** The first Play upload should not be the first time `bundleRelease` is run. An unsigned AAB in CI is enough as a compile check; signing stays operator-side.
- **Recommended fix:** Add `:app:bundleRelease` to the existing Gradle check job (still unsigned in CI). Document how a human produces the signed AAB locally.
- **Estimated complexity:** Small.
- **Blocks closed testing:** **Yes** if `bundleRelease` is broken; cheap to verify now.

---

## P1 — SHOULD FIX DURING THE 4-WEEK CLOSED TEST

Important stability, UX, compatibility, and the billing path. None of these should delay the first closed-test upload.

### P1-1. Play Billing + 4-week trial + lifetime unlock (not for day-one upload)

- **Problem:** There is no BillingClient, trial clock, or lifetime SKU. Product intent is a 4-week full-featured trial then $9.99 lifetime. Closed testers are granted the app for free, so this must not gate the test.
- **Evidence:** No billing dependency or licence types in `app/build.gradle.kts` or `app/src/main`.
- **Why it matters:** Production / paid launch cannot ship without it. The closed-test window is the right time to implement and have the same testers exercise the purchase path (Play licence testers) without restricting the trial.
- **Recommended fix:** After the first AAB is on the closed track, add Play Billing for a single managed-product lifetime SKU, a local trial start timestamp, and an unlock that is **full-featured** during trial. Grant closed testers via Play’s licence-testing / complimentary product, not by stripping features. Do not change the $9.99 / 4-week strategy.
- **Estimated complexity:** Medium–large (new Play Console product, BillingClient, local licence store, settings UI, tests). Do **not** start this before the AAB is uploaded.
- **Blocks closed testing:** **No**.

### P1-2. Discover detail navigation can open the wrong library book

- **Problem:** Unsaved Discover results navigate with `item.id.takeIf { it > 0 } ?: existing.hashCode().toLong()`, where `existing` is an `indexOfFirst` `Int`. Re-opening a recently-viewed unsaved result at list index `1` navigates to id `1`. `BookDetailViewModel.loadItem` loads Room **before** `SelectedItemHolder`, so a real library row with id `1` wins.
- **Evidence:** `DiscoverViewModel.selectSearchResult`; `BookDetailViewModel.loadItem`; `SelectedItemHolder` is in-memory only.
- **Why it matters:** Browse → book details is on the core tester journey. Wrong-book display is confusing, not a crash or data-loss.
- **Recommended fix:** Use a dedicated unsaved-detail route or a sentinel id that never queries Room first (for example always prefer the holder when `item.id <= 0`). Add a unit test for the collision. Process-death on unsaved detail (“Book not found”) can stay as a follow-up.
- **Estimated complexity:** Small.
- **Blocks closed testing:** **No**.

### P1-3. Download notification does not open Library

- **Problem:** Download notifications set `MainActivity.EXTRA_OPEN_TAB = "library"`, but `MainActivity` never reads the extra. Tapping the notification opens Home.
- **Evidence:** `DownloadNotificationManager`; `MainActivity.onCreate`.
- **Why it matters:** Testers tracking a download expect to land on Library / the transfer. Playback and downloads still work.
- **Recommended fix:** Read `EXTRA_OPEN_TAB` and navigate to Library (and handle `onNewIntent`).
- **Estimated complexity:** Small.
- **Blocks closed testing:** **No**.

### P1-4. First-run empty Home does not offer Import

- **Problem:** Onboarding (Import / Discover / Debrid / Source) lives on empty **Library**, not Home. Home’s empty state only offers “Browse Discover”. “Add Debrid Token” goes to general Settings, not the debrid section.
- **Evidence:** `LibraryScreen` + `OnboardingScreen`; `HomeScreen` empty CTA.
- **Why it matters:** Start destination is Home. Testers who never open Library may miss local import — the path that works with zero providers.
- **Recommended fix:** Add Import to the Home empty state; deep-link the debrid CTA into the Downloads/provider settings sub-screen.
- **Estimated complexity:** Small.
- **Blocks closed testing:** **No**.

### P1-5. No hosted crash / ANR signal except Play pre-launch

- **Problem:** There is no Crashlytics/Sentry/uncaught-exception handler. That matches the local-first / no-telemetry rule.
- **Evidence:** Grep across `app/src/main` for crash reporters is empty.
- **Why it matters:** Closed-test crashes will show in Play Console’s Android Vitals / pre-launch report after upload. Testers must have a way to send reports (email, GitHub issues). Adding a third-party crash SDK would be a privacy-policy and Data safety change.
- **Recommended fix:** Use Play’s pre-launch report and Vitals during the test. Add a Settings “Report a problem” that opens the public issue tracker or support email. Do not add analytics.
- **Estimated complexity:** Small (support link) to medium (optional local crash file, still no telemetry).
- **Blocks closed testing:** **No**.

### P1-6. Support contact missing from privacy policy and store listing

- **Problem:** Policy ends with “No separate Forge & Fable contact email is defined in this repository.” Play store listing requires a support email.
- **Evidence:** `docs/privacy-policy.md` last paragraph.
- **Why it matters:** Testers and Play review need a contact. The address is an operator decision; inventing one in git would be wrong.
- **Recommended fix:** Owner picks a support email, puts it in Play Console Store settings, then updates the policy.
- **Estimated complexity:** Trivial once the email exists.
- **Blocks closed testing:** Play Console blocks listing without a contact email; that is an operator step, not a code bug.

### P1-7. Store listing assets are not Play-ready in-repo

- **Problem:** Adaptive icon exists in the app, but Play still needs a 512×512 high-res icon, a 1024×500 feature graphic, and at least two phone screenshots uploaded in Console. The old root `screenshot1.jpg` / `screenshot2.jpg` were informal device shots (including historical raw error text that `SourceErrorPresenter` now hides). They were removed from the repo in Dec 2026 during the open-source tidy-up.
- **Evidence:** `app/src/main/res/mipmap-anydpi/ic_launcher.xml`; `drawable-nodpi/ic_launcher_foreground.png` (1024×1024 foreground); the old repo-root screenshots (removed Dec 2026).
- **Why it matters:** Closed-test store listing cannot be saved without these Console assets.
- **Recommended fix:** Capture current-UI phone screenshots (Home, Library, Player, Discover) on a physical device or emulator; export 512 icon and 1024×500 feature graphic; upload in Console. Do not treat the old root JPGs as listing assets. They have been removed from the repo.
- **Estimated complexity:** Operator / design, not engineering.
- **Blocks closed testing:** **Yes as Console work**, not as a code fix.

### P1-8. Kindle share on API 30+ may need `<queries>`

- **Problem:** No `<queries>` for `ACTION_SEND` / `ACTION_SEND_MULTIPLE`. Kindle export uses `Intent.createChooser`.
- **Evidence:** `AndroidManifest.xml`; `KindleExportWorker`.
- **Why it matters:** If the chooser is empty on some API 30+ devices, Send-to-Kindle fails. Audiobook playback is unaffected.
- **Recommended fix:** Manual test on API 30+ / 35; add package-visibility queries only if the chooser is empty.
- **Estimated complexity:** Small.
- **Blocks closed testing:** **No**.

### P1-9. `user_settings` row is created on first Settings visit

- **Problem:** Startup recovery reads `userSettingsDao.get()?.allowMobileDataDownloads == true` and otherwise defaults. The singleton row is upserted when Settings opens.
- **Evidence:** `ForgeAndFableApp.onCreate`; `SettingsViewModel`.
- **Why it matters:** Defaults still apply, so no crash. Some preferences are not durable until Settings is opened once.
- **Recommended fix:** Seed a default `UserSettingsEntity` on first launch.
- **Estimated complexity:** Small.
- **Blocks closed testing:** **No**.

---

## P2 — POST-LAUNCH (do not delay closed testing)

### P2-1. 21 MB debug APK committed at repo root

- **Problem:** `ForgeAndFable-debug.apk` (~21 MB) is tracked. `.gitignore` does not exclude `*.apk` / `*.aab` / `*.jks`.
- **Evidence:** `git ls-files`; `.gitignore`.
- **Why it matters:** Repo bloat and confusion with Play artifacts. Does not affect upload.
- **Recommended fix:** Stop tracking the APK, gitignore `*.apk` / `*.aab` (keep the debug JKS if shared debug installs still matter).
- **Estimated complexity:** Trivial.
- **Blocks closed testing:** **No**.

### P2-2. Debug keystore and plaintext debug passwords in Gradle

- **Problem:** `app/keystores/forgeandfable-debug.jks` is committed; passwords are in `app/build.gradle.kts`. Debug application id is `com.forgeandfable.debug`, so this cannot be used as the Play upload key.
- **Why it matters:** Fine for shared debug installs; catastrophic if reused for Play.
- **Recommended fix:** Keep for debug. Never use it as the upload key. Optionally move debug passwords to env later.
- **Estimated complexity:** None for closed test.
- **Blocks closed testing:** **No**.

### P2-3. Hardcoded Compose strings / no translations

- **Problem:** `strings.xml` only contains `app_name`. UI copy is hardcoded in Compose.
- **Why it matters:** Play does not require extra locales for closed testing. Localization is post-launch polish.
- **Recommended fix:** Extract strings when doing a localisation pass.
- **Estimated complexity:** Medium.
- **Blocks closed testing:** **No**.

### P2-4. Android Auto / Automotive extra review surface

- **Problem:** `PlaybackService` is an exported `MediaLibraryService` with Auto/Automotive intent filters; `uses-feature android.hardware.type.automotive` is `required=false`. Untrusted controllers are rejected (`CarMediaSessionCallback`).
- **Why it matters:** Phone closed testers do not need Auto. Console may ask media/Auto questions. Removing Auto now would be a product cut, not a crash fix.
- **Recommended fix:** Leave it. In Console, declare media playback FGS honestly. Do not advertise Auto in the listing until someone tests it on a car unit.
- **Estimated complexity:** Console form only.
- **Blocks closed testing:** **No** (unless a reviewer flags it — then answer the media questionnaire).

### P2-5. Historical Room schema snapshots missing for some early versions

- **Problem:** Snapshots exist for 2, 3, 6, 8–20, 23–28. Missing 1, 4, 5, 7, 21, 22. Migrations still exist in code; instrumentation covers v20→latest and the recent named hops.
- **Why it matters:** Closed testers install fresh or from recent alphas. Ancient snapshot gaps are not a launch crash.
- **Recommended fix:** Keep current instrumentation mandatory; backfill snapshots only if an old-upgrade bug appears.
- **Estimated complexity:** Medium (and low value).
- **Blocks closed testing:** **No**.

### P2-6. CI publishes debug APKs, not Play builds

- **Problem:** `release-debug` job is useful for sideload alphas and confusing next to Play.
- **Recommended fix:** Keep alphas for GitHub testers; add a manual `workflow_dispatch` signed-AAB job later when secrets exist.
- **Estimated complexity:** Medium (secrets).
- **Blocks closed testing:** **No**.

### P2-7. Full marketing website

- **Problem:** A GitHub Pages landing site is already drafted on other branches (fonts, screenshots, HTML policy).
- **Recommended fix:** Merge that work after the privacy-policy URL is live. Do not block the test on copy/design.
- **Estimated complexity:** Medium (already mostly done elsewhere).
- **Blocks closed testing:** **No**.

### P2-8. Broader device coverage for Media3 / WorkManager / readers

- **Problem:** `TODO.md` lists wider device tests. Unit coverage is strong; instrumentation is migration-heavy.
- **Recommended fix:** Use closed testers as the device matrix. Add focused instrumentation only for bugs they hit.
- **Estimated complexity:** Ongoing.
- **Blocks closed testing:** **No**.

---

## P3 — IDEAS / FUTURE FEATURES

Not release requirements.

| Idea | Notes |
| --- | --- |
| Finer loading indicators per catalogue provider | `TODO.md` product polish |
| Richer source-quality signals | Needs reliable provider data |
| Queue-level pause/resume + richer notification actions | Preserve cancellation semantics |
| Discover process-death recovery for unsaved results | Persist pending item or save-on-open |
| Third-party crash SDK | Conflicts with no-telemetry stance unless it is opt-in |
| Accounts / cloud sync / telemetry | Explicitly out of scope |
| Dependency upgrades for their own sake | Do not batch-bump for closed test |
| AGENTS.md schema version 27 → 28 | Doc drift only |
| Extract native 16 KB page-size work | No NDK/jniLibs; not applicable |

---

## What was inspected and is **not** a closed-test blocker

These were traced, not assumed from a single file:

| Topic | Finding |
| --- | --- |
| Room / migrations | v28 in `@Database` and `AppDatabase.VERSION`; all migrations registered; no destructive fallback; CI emulator job runs `AppDatabaseMigrationTest` |
| Backup / restore | `BackupSanitizer` on export **and** import; checksum + schema gate; local files preserved on conflict; Android backup exclusions for DB, downloads, encrypted prefs |
| Credentials | TorBox/RD in `EncryptedTokenProvider`; scraper secrets in `EncryptedScraperSecretStore`; legacy inline migration fail-closed |
| Playback | HTTPS required in release; debug HTTP loopback-only; local files independent of cleartext; progress saved ~10s + pause/stop; restore on cold start |
| Downloads | Foreground `dataSync`, locks, cancellation markers, bounded retry, startup recovery, multipart resume without persisting provider URLs |
| FileProvider | `exported=false`; paths limited to `downloads/` and `imports/`; artwork stays outside that boundary |
| WebView (EPUB) | JS off, file/content access off, network loads blocked, navigation overridden, HTML sanitised |
| Logging | Release HTTP logs `NONE`; debug `BASIC` with Authorization redaction; `SensitiveDataRedactor` on provider errors |
| Cleartext | Release `usesCleartextTraffic=false`; debug overlay only |
| Source errors | `SourceErrorPresenter` already hides the raw “HTTP 400” / JSON-token dumps visible in old root screenshots |
| Onboarding | Empty-library CTA, not a blocking wizard; local import works with no debrid key |
| Exported components | Launcher activity + Media3 session (trusted/own-app gate); cancel receiver and FileProvider not exported |
| AD_ID / ads | None in merged release manifest or dependencies |
| 16 KB page size | No native code |
| Target API | 36 meets current Play target-API floor (35+) |
| Unit tests | `:app:testDebugUnitTest` succeeded during audit (~843 tests) |

---

## Release checklist

### BUILD

- [ ] `:app:testDebugUnitTest` green
- [ ] `:app:lintDebug` and `:app:lintRelease` green
- [ ] `:app:assembleRelease` green (R8 / minify)
- [ ] `:app:bundleRelease` green (AAB exists)
- [ ] R8 mapping retained locally for any tester crash (`app/build/outputs/mapping/release/`)
- [ ] Release `applicationId` is `com.forgeandfable` (no `.debug`)
- [ ] `versionName` / monotonic `versionCode` set for **this** Play upload (`-PversionCode=N`, never reuse)
- [ ] `targetSdk` / `compileSdk` 36, `minSdk` 26
- [ ] Release signing uses a **new** upload keystore, not `forgeandfable-debug.jks`
- [ ] Keystore, passwords, and `keystore.properties` are **not** committed
- [ ] No production secrets in git (Gitleaks job)
- [ ] Debug-only cleartext / HTTP logging / `.debug` applicationId do not appear in the release merged manifest
- [ ] Do not upload `ForgeAndFable-debug.apk`

### CORE USER JOURNEY (manual on a real device)

Install signed Play build (or internally signed AAB) then:

1. Launch; notification permission prompt; Home loads.
2. Empty Home / Library; reach onboarding actions.
3. **Local import** of an audiobook **without** configuring TorBox/RD.
4. Library → book details → Play → pause/resume → seek → lock screen / notification controls.
5. Kill app; reopen; position restored.
6. Optional: configure TorBox **or** Real-Debrid (not both as active download providers).
7. Discover search → open a result → add to library.
8. Start a download; confirm foreground notification; interrupt (airplane / force-stop); reopen; transfer resumes or is recoverable.
9. Offline play of the downloaded file.
10. Import an EPUB and/or PDF; reader opens; progress persists.
11. Settings → backup export; restore into a fresh install (credentials must be re-entered).
12. Background: leave player running, switch apps, return.

Ebook/Kindle export is valuable but secondary to audiobook play + download for this test.

### DATA

- [ ] Fresh install opens (schema 29)
- [ ] Upgrade from a recent debug alpha (if any tester has one) migrates rather than wipes
- [ ] Process death during playback does not lose more than ~10s of progress
- [ ] Backup restore refuses newer schema; merge keeps local files
- [ ] Provider tokens survive process death; uninstall clears Keystore-backed secrets as expected

### NETWORKING

- [ ] Discover / catalogue with airplane mode: friendly empty/error, no crash
- [ ] Invalid TorBox/RD token: authorization error, not a raw dump
- [ ] Scraper HTTP 4xx/5xx/HTML/JSON parse: friendly `SourceErrorPresenter` copy
- [ ] Slow network: timeouts (30s) surface; user can cancel
- [ ] Download retry respects Wi‑Fi / mobile setting

### SECURITY

- [ ] No credentials in logs (`adb logcat` while saving a token)
- [ ] Scraper 302 to a private host fails closed (after P0-3)
- [ ] FileProvider cannot share `filesDir/artwork/`
- [ ] EPUB WebView cannot load `https://` or run JS
- [ ] Release build cannot play `http://` remote audio
- [ ] Exported `PlaybackService` rejects untrusted, non-own controllers

### PLAY STORE (Console — owner)

Closed testing can start once the **app** and **store listing** setup on the dashboard are complete enough to create a closed-track release. Personal developer accounts created after 13 Nov 2023 must later keep **12 testers opted in for 14 continuous days** before applying for **production** — that is a production-access rule, not a prerequisite to *starting* closed testing.

**Must configure in Play Console before testers can install from Play:**

- [ ] Create app: default language, name “Forge & Fable”, app (not game), **Free** (IAP comes later; do not list it as a paid download)
- [ ] App category (Books & Reference or similar)
- [ ] Store listing: short description (≤80), full description (≤4000)
- [ ] 512×512 icon, 1024×500 feature graphic, ≥2 phone screenshots
- [ ] Privacy policy HTTPS URL
- [ ] Support email
- [ ] Content rating questionnaire
- [ ] Target audience / News app / COVID / Data safety declarations
- [ ] Data safety: no ads, no AD_ID, no Forge & Fable account; declare on-device library data; declare optional sharing with TorBox / Real-Debrid / catalogue / user scrapers; declare encrypted credentials on device
- [ ] Foreground services: Media playback + Data sync (downloads)
- [ ] Play App Signing enrolled; upload key is the key that signed the AAB
- [ ] Closed testing track created; testers added (email list or Google Group); opt-in link sent
- [ ] Recruit testers who will **actually open and use** the app (Play evaluates engagement before production access)

**Do not invent extra Play requirements.** Do not submit production until the 4-week test has produced real usage and the billing/trial path exists.

---

## Implementation order for remaining engineering (after this document)

1. P0-1 signing wiring + BUILD.md (no secrets in git).
2. P0-2 Jekyll-publishable privacy policy page.
3. P0-3 scraper redirect fail-closed + unit test.
4. P0-4 `bundleRelease` in CI.
5. Stop. Upload. Invite testers.
6. During the test: P1-2 Discover id, P1-3 notification tab, P1-4 Home import CTA, then P1-1 billing/trial.

---

## Operator actions this repo cannot finish

1. Generate and back up the Play **upload** keystore.
2. Enable GitHub Pages for `/docs`.
3. Fill Play Console listing, questionnaires, and tester list.
4. Capture current-UI screenshots and a feature graphic.
5. Choose a support email.
6. Enrol Play App Signing on first AAB upload.
7. Keep `versionCode` monotonic across uploads.

Until those exist, the app can be built and internally signed, but testers cannot install from Google Play.
