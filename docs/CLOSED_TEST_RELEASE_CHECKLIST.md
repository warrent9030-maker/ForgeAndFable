# Closed-test release checklist

Status after operator pack on 17 August 2026 (branch `cursor/closed-test-ops-a83c`).  
Full findings: `docs/CLOSED_TEST_RELEASE_PLAN.md`.

Legend: `[x]` done in this branch, already true in `main`, or confirmed by the operator. `[ ]` still open.

Play Console listing and questionnaires were confirmed set up on 16 August 2026. This private repo **cannot** serve GitHub Pages (`has_pages: false`; the GitHub API returns 403 for Pages enablement). `https://warrent9030-maker.github.io/ForgeAndFable/` returns 404. If Console already has a different public HTTPS policy URL, that is fine — do not use a private GitHub blob link.

---

## Must be completed before uploading AAB

- [x] Release minify/R8 succeeds (`:app:minifyReleaseWithR8` as part of `bundleRelease`)
- [x] Unsigned `bundleRelease` succeeds (`app/build/outputs/bundle/release/app-release.aab`, ~12 MB, package `com.forgeandfable`)
- [x] `lintRelease` reports 0 errors
- [x] Debug-only cleartext / `.debug` applicationId stay off the release variant
- [x] Optional upload-key signing is wired (`FORGE_RELEASE_*` / `keystore.properties`); debug JKS is not used for Play
- [x] No production keystore or passwords committed (`keystore.properties` gitignored)
- [x] Scraper HTTP redirects fail closed (unit test `searchDoesNotFollowRedirectsEvenWhenClientWould`)
- [x] Privacy policy is a Jekyll page (`docs/privacy-policy.md` → `/privacy-policy.html`)
- [x] Unit tests green (`:app:testDebugUnitTest`)
- [x] Generate a **new** Play upload keystore offline and keep it out of git (PKCS12 alias `upload`, DN `CN=Forge and Fable Upload Key`, cert SHA-256 `03A309CB88F1180D16ADFEEEC458C9915E5DE367D2B9FF318A60FCE02AD36812`). Not the debug JKS.
- [x] Produce a **signed** AAB: `./gradlew :app:bundleRelease -PversionCode=1` with `FORGE_RELEASE_*` set (`com.forgeandfable` / `0.1.0-alpha`). Sideload APK verifies APK Signature Scheme v2.
- [x] Use a monotonic `versionCode` (Play package `com.forgeandfable` has not used a Play upload yet; GitHub debug APKs are `com.forgeandfable.debug` and do not consume this code)
- [ ] Host the privacy policy on a **public HTTPS** URL. Making this private repo public for `/docs` Pages, or pointing Console at a page you already host, are the two options. A generated `privacy-policy.html` is in the closed-test pack.
- [x] Keep the R8 mapping file from that signed build (`app/build/outputs/mapping/release/mapping.txt`)

---

## Must be tested manually

On the **signed Play build** (not the GitHub debug APK). 17 August 2026 run used `app-release-versionCode-1.apk` on a software-emulated Pixel 5 (nested KVM is broken in this VM, so the emulator is TCG-only and System UI ANRs are frequent):

- [x] Fresh install → launch → Home (empty shelf, no crash)
- [x] Notification permission prompt does not crash (`pm grant POST_NOTIFICATIONS`; no crash dialog)
- [ ] Import a local audiobook with **no** debrid token via the in-app picker — **blocked here**. Library → Import Files opened Downloads with `Tiny_Test_Audiobook.mp3` and `Tiny_Test_Book.epub` visible; System UI ANRs froze the document picker. Later player/reader steps used the same files placed in `files/imports/` so those checks could run. Re-run SAF import on a hardware device or accelerated emulator.
- [x] Library → details → play → pause/resume → seek (`Tiny Test Audiobook`, player at 0:07, pause icon)
- [x] Lock-screen / notification media controls (shade shows Forge and Fable / Tiny Test Audiobook play-pause)
- [x] Force-stop → relaunch → progress restored (detail **Resume - 96%**, Home Continue **96% complete**)
- [ ] Discover search → open result → add to library — search **"hobbit"** returned Audible *The Hobbit* results; did not open/add a result in this run
- [ ] Optional: configure TorBox **or** Real-Debrid → search source → download (skipped; no provider token)
- [ ] Interrupt a download → reopen app → transfer recovers (skipped)
- [x] Playback of a local completed file with no debrid token (the seeded MP3). A Play-downloaded debrid file was not used.
- [x] Open an EPUB: reader chrome opened (**Chapter 1 of 1**, 0% read, 16 pt). WebView body stayed black on this SwiftShader GPU; confirm text on a real device.
- [x] Settings backup export / restore: wrote `Download/ForgeAndFable_backup_*.ffbackup.gz`; restore **0 imported · 2 merged · 0 queued for re-download**
- [ ] Airplane mode: catalogue/source errors are friendly, no crash — airplane was toggled; Discover was not re-run under airplane
- [ ] `adb logcat` while saving a provider token shows no raw secret (skipped; no token entered)

---

## Must be configured in Play Console

- [x] Create app: name Forge & Fable, **Free**, Books & Reference (or equivalent)
- [x] Support email
- [x] Privacy policy URL entered in Console (confirm it is a public HTTPS page, not a private GitHub file)
- [x] Short description (≤80) and full description (≤4000)
- [x] 512×512 icon, 1024×500 feature graphic, ≥2 **current-UI** phone screenshots
- [x] Content rating questionnaire
- [x] Target audience / Data safety (no ads, no AD_ID, on-device library, optional third-party network, encrypted credentials on device)
- [x] Foreground services: Media playback + Data sync
- [x] Play App Signing enrolled; first upload uses the new upload key
- [ ] Closed testing track rolled out with the signed AAB
- [ ] Tester emails or Google Group invited; opt-in link sent
- [ ] Testers who will actually open and use the app (needed later for production access: 12 opted-in for 14 days on personal accounts created after 13 Nov 2023)

---

## Can wait until testers report issues

- [ ] Play Billing, 4-week trial clock, $9.99 lifetime SKU
- [ ] Discover unsaved-result id collision
- [ ] Download notification opening Library
- [ ] Home empty-state Import CTA
- [ ] Seed `user_settings` on first launch
- [ ] Kindle `<queries>` if the share sheet is empty on API 30+
- [ ] Stop tracking `ForgeAndFable-debug.apk`
- [ ] Crash SDK / analytics (do not add unless privacy policy changes)
- [ ] Localisation / string extraction
- [ ] Android Auto as a marketed feature
