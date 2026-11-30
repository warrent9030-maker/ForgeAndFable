# Closed-test release checklist

Status after P0 engineering on 16 August 2026 (branch `cursor/closed-test-release-plan-f4db`).  
Full findings: `docs/CLOSED_TEST_RELEASE_PLAN.md`.

Legend: `[x]` done in this branch, already true in `main`, or confirmed by the operator. `[ ]` still open.

Play Console listing and questionnaires were confirmed set up on 16 August 2026. GitHub Pages is **not** live on this private repo (`has_pages: false`; `https://warrent9030-maker.github.io/ForgeAndFable/` returns 404). If Console already has a different public HTTPS policy URL, that is fine — do not use a private GitHub blob link.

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
- [x] Generate a **new** Play upload keystore offline and keep it out of git
- [x] Produce a **signed** AAB: `./gradlew :app:bundleRelease -PversionCode=N` with `FORGE_RELEASE_*` set
- [x] Use a monotonic `versionCode` (do not upload `1` if a higher code was already used)
- [ ] Enable GitHub Pages from `/docs` and confirm `https://<owner>.github.io/<repo>/privacy-policy.html` loads
- [ ] Keep the R8 mapping file from that signed build

---

## Must be tested manually

On the **signed Play build** (not the GitHub debug APK):

- [ ] Fresh install → launch → Home
- [ ] Notification permission prompt does not crash
- [ ] Import a local audiobook with **no** debrid token
- [ ] Library → details → play → pause/resume → seek
- [ ] Lock-screen / notification media controls
- [ ] Force-stop → relaunch → progress restored
- [ ] Discover search → open result → add to library
- [ ] Optional: configure TorBox **or** Real-Debrid → search source → download
- [ ] Interrupt a download → reopen app → transfer recovers
- [ ] Offline playback of a completed download
- [ ] Open an EPUB and/or PDF
- [ ] Settings backup export / restore (credentials must be re-entered)
- [ ] Airplane mode: catalogue/source errors are friendly, no crash
- [ ] `adb logcat` while saving a provider token shows no raw secret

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
- [x] Closed testing track rolled out with the signed AAB (live as of 12 Nov 2026)
- [x] Tester emails or Google Group invited; opt-in link sent
- [x] Testers who will actually open and use the app (needed later for production access: 12 opted-in for 14 days on personal accounts created after 13 Nov 2023) — 14+ testers for 2+ weeks as of 12 Nov 2026

---

## Can wait until testers report issues

- [ ] Play Billing, 4-week trial clock, $9.99 lifetime SKU
- [ ] Discover unsaved-result id collision
- [ ] Download notification opening Library
- [ ] Home empty-state Import CTA
- [ ] Seed `user_settings` on first launch
- [ ] Kindle `<queries>` if the share sheet is empty on API 30+
- [x] Stop tracking `ForgeAndFable-debug.apk`
- [ ] Marketing website branch
- [ ] Crash SDK / analytics (do not add unless privacy policy changes)
- [ ] Localisation / string extraction
- [ ] Android Auto as a marketed feature
