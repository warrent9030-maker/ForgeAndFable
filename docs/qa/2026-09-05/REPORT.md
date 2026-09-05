# Emulator QA — 5 September 2026

Follow-up: the defects below were subsequently repaired. See [fix verification](FIX-VERIFICATION.md) for the updated results; this report preserves the original findings.

**Outcome: core downloads, cached streaming, local playback, and EPUB reading work, but this build is not a clean pass.** Live testing found cache-detection and ebook-navigation defects that the existing unit suite does not catch.

Tested commit: `c419343` (`feat(sources): prefer cached debrid sources and make the wait survivable`). Pixel 6 AVD `ForgeFablePixel`, Android 15 / API 35, x86_64, debug application `com.forgeandfable.debug`. JDK 17.0.20, Gradle 8.14.5. Current source/database schema is 29; the project map still describes 28 and the supplied agent guide describes 27. No schema or production source was changed in this test pass.

The user entered the credentials in the emulator. No keys, authenticated URLs, raw provider responses, or credential stores are included in these artifacts. Live assertions run only with the explicit `forgeLiveTorBox=true` instrumentation argument.

## Automated results

| Check | Result |
| --- | --- |
| Fresh `:app:testDebugUnitTest --rerun` | **964 passed**, zero failures/errors/skips |
| Debug APK build | Passed |
| Debug lint | Passed, 7 existing KTX suggestion warnings |
| Release lint | Passed, 7 KTX suggestion warnings |
| Release APK, AAB, R8 tasks | Passed; unchanged compilation/R8 tasks reused Gradle outputs |
| Backup import instrumentation | **5 passed** |
| Room migration instrumentation, including v20→latest and v28→v29 | **7 passed** |
| Linked-edition progress instrumentation | **9 passed** |
| Android Auto MediaBrowser browse/search instrumentation | **7 passed** |
| Navigation route instrumentation | **4 failed with process crashes**, reproduced individually |
| Added opt-in live TorBox checks | **1 passed, 1 failed** |

Across the device tests: **29 passed and 5 failed out of 34 distinct tests**. The first combined run aborted at the first navigation crash; the other three navigation tests and the seven car tests were then run separately. The normal route failures are test-harness failures, not proof that those four real app routes crash in ordinary use.

The initial lint failure was caused by an unescaped drive separator in the machine-local SDK path. `local.properties` was corrected to `sdk.dir=C\:/Users/Warren/.forge-tools/android-sdk`, and lint analysis/report tasks were explicitly rerun to discard the stale result. That file is gitignored.

## Confirmed defects

### 1. High priority: cached TorBox content is reported as uncached

The live cache endpoint returned HTTP 200 with an object containing the requested hash. It did **not** contain a top-level `cached` field. The production repository returned `false` for that already-ready torrent. This compromises cache badges and the preference for immediately playable sources.

- Reproduction: run `TorBoxLiveIntegrationTest#cacheCheckRecognizesTorrentAlreadyReadyInAccount` against an account with a ready torrent.
- Cause: `TorBoxCacheResponse.data` expects `TorBoxCacheData`, whose `cached` property defaults to false. `TorBoxRepository.checkCached` reads that property instead of handling the hash-keyed response.
- Source: `app/src/main/java/com/forgeandfable/data/remote/model/TorBoxModels.kt:92`, `app/src/main/java/com/forgeandfable/data/repository/TorBoxRepository.kt:43`.
- Evidence: [live-provider-results.txt](live-provider-results.txt). The live test is retained as an opt-in regression check.

### 2. High priority: Home sends an EPUB to the audio player

After importing and reading `ForgeQA.epub`, restart the app. On Home, the ebook appears under “Recently played” with a **Play** button. Tapping that button opens an audio mini-player titled `ForgeQA`, showing `0:00 left in book`, instead of opening the reader. Logcat records `ExoPlaybackException: Source error` caused by `UnrecognizedInputFormatException` because the audio extractors cannot read the EPUB. Opening its detail page and using **Read / Resume** works.

- Cause: `HomeContinueSection` sends all entries through `onPlayClick`; the callback calls `LibraryViewModel.playItem` and the audiobook playback coordinator without routing ebooks to the reader.
- Source: `app/src/main/java/com/forgeandfable/ui/screens/home/HomeScreen.kt:142`, `HomeScreen.kt:298`, `LibraryViewModel.kt:357`.
- Evidence: [ebook-sent-to-audio-player.png](ebook-sent-to-audio-player.png).

### 3. Medium priority: background sync rejects otherwise working sources

Both AudiobookBay and “Forge & Fable Best Search - Audiobooks + Ebooks” pass ordinary searches, but the background worker logged HTTP 400 for both. `SyncWorker` calls `scraperEngine.search(config, "")`, even when a source requires a nonempty query, then marks the source as an error and retries when all fail. This can make a healthy search-only source appear broken.

- Source: `app/src/main/java/com/forgeandfable/domain/sync/SyncWorker.kt:53`.
- Evidence: emulator `ForgeSyncWorker` errors for both sources at 18:07:13; normal searches returned results before and afterward.
- Remedy direction: distinguish browsing/sync capability from required-query search rather than treating an unsupported empty search as an outage.

### 4. Medium priority: metadata imports contain wrong or missing fields

- TorBox Inbox entry `Allen Eskens - The Life We Bury` became title **Allen Eskens**, author **The Life We Bury**.
- Other imported titles acquired directory fragments in their author field. A hyphen inside `looking-glass` split the ebook title incorrectly.
- The controlled EPUB contains `dc:title=Forge QA Reader Test` and `dc:creator=Forge QA`, but the library displayed filename **ForgeQA** and **Unknown Author**, including after reading/restarting.

TorBox's `parseTitleAuthor` treats the first hyphen, including one without surrounding spaces, as a title/author delimiter. This is not sufficient for provider filenames, paths, or author-first naming. Local EPUB import also did not use the available package metadata in this test.

- Source: `app/src/main/java/com/forgeandfable/data/repository/TorBoxRepository.kt:548`, `TorBoxRepository.kt:580`; local import code under `data/import/`.
- Repro fixture: [ForgeQA.epub](ForgeQA.epub), with [generation script](make-epub-fixture.ps1).

### 5. Medium priority: the navigation test harness crashes

All four methods in `AppNavigationRouteTest` independently ended with `IllegalStateException: State must be at least 'CREATED' to be moved to 'DESTROYED'` for a navigation back-stack entry. The process crash prevents the remainder of a combined suite from running.

The fixture constructs a new `TestNavHostController` inside composition without `remember`, and tests drive navigation outside `composeRule.runOnIdle`. Those are candidates to repair and retest; this pass did not change the harness. Ordinary Home/Library/Discover/detail/reader navigation was exercised separately and did not reproduce this teardown crash.

- Source: `app/src/androidTest/java/com/forgeandfable/ui/navigation/AppNavigationRouteTest.kt:29`.

## Other observed limitations

- **Pause preserves state, but not partial bytes.** Pausing an 81.7 MB M4B at 67%, force-stopping, and reopening retained the paused state and 67% display. Resuming restarted the transfer; it was later observed at 38%, then completed successfully. `AppStorageDownloader` deletes the temporary file on cancellation and creates a new one per call. Its UI can imply more resumability than the transfer implementation provides.
- **Preparation feedback is easy to miss.** A stream attempt showed “Resolving” on its source row while progress/cancel/background-preparation messaging was below the entire source list. The eventual “will be ready to play when…” message was visibly truncated. The initial Alice and Tolkien source attempts entered background preparation rather than producing immediate playback.
- **Connection Test and Save are distinct.** The initial queue returned raw `HTTP 401` while the input-field connection test verified successfully. After saving/enabling, queue access worked. The verification action uses the edited key; normal requests use the persisted key. This is a confusing setup flow, not evidence that the user's key was invalid.
- **Unavailable entries need clearer status.** A second audiobook returned “Unable to resolve audiobook audio.” A WebDL ebook remained Waiting with network available. These were not classified as confirmed app defects because cached/provider readiness was not established for those individual entries. Test-initiated device downloads for them were cancelled.

## Manual/live checks that passed

| Flow | Evidence |
| --- | --- |
| Source search and catalogue integration | Alice and Hobbit searches returned catalogue results and source candidates; AudiobookBay test returned 20 results; aggregate source had returned 22 results |
| TorBox saved credentials and queue | Verified authentication; queue loaded processing and cached entries; credentials survived app restarts |
| TorBox Inbox and filtering | Book/audio entries were listed; Audio filter worked; selected entries were added to the library |
| Actual device download | Alice M4B completed; managed file size **85,632,713 bytes**; subsequently decoded and played |
| Pause and process-death persistence | Paused at 67%, restarted the app, still paused; explicit resume completed the download, with the byte-restart limitation above |
| Cancellation | Test-initiated device jobs disappeared from the active-download list; cancelled cached content could subsequently stream |
| Cached remote streaming | Cancelled device download for an existing cached M4B, then Play successfully streamed it; no completed local file existed for that title |
| Remote seek/background/media controls | Seek to about 2:14:35 worked and time advanced; Android MediaSession stayed PLAYING after Home; media pause stopped it |
| Live HTTPS transfer | Production URL resolution succeeded; CDN Range request returned **HTTP 206** and bytes; separate CDN client sent no provider Authorization header |
| Local/offline playback | Alice played with Android reporting **Active default network: none**, including after force-stop and reopen |
| Player controls | Play/pause; forward/back 10 seconds; seek; speed to 1.5×; sleep timer enable/disable; chapter-next; bookmark creation and jump |
| Playback persistence | Position, 1.5× speed, and bookmark survived restart; another title used its own 1× speed |
| EPUB import/rendering | System file picker imported the fixture; both chapters rendered; [screenshot](epub-reader.png) |
| EPUB controls/persistence | Next chapter; font 16→17 pt; bookmark with note; restart returned to chapter 2, 50%, 17 pt; saved note still present |

Playback here means the player decoded media and its position advanced, corroborated by MediaSession state. Human listening quality, speaker output, and Bluetooth hardware were not assessed.

## Re-running the live checks

Build/install the debug and instrumentation APKs using JDK 17 and the SDK configured in `BUILD.md`. Save a valid TorBox key in Sources on a test emulator with at least one cached audio file. Then:

```text
adb -s emulator-5554 shell am instrument -w -r -e forgeLiveTorBox true -e class com.forgeandfable.data.remote.TorBoxLiveIntegrationTest com.forgeandfable.debug.test/androidx.test.runner.AndroidJUnitRunner
```

These tests inspect existing provider content and request a bounded range of media; they do not submit new torrents, export keys, or change the account. Without the explicit argument they are skipped.

## Scope and final state

This is a broad emulator test, not a guarantee that every device/provider combination works. Physical Android Auto/DHU, Bluetooth/headphones, overnight sleep-timer expiry, long battery/background stress, expired-URL fault injection, full live multipart completion, PDF/MOBI UI reading, Kindle email delivery, Real-Debrid, and manual backup picker round trips were not verified. Some related policies have unit/instrumentation coverage, which is not equivalent to live validation.

Wi-Fi/network access was restored and playback stopped. Test library entries, the downloaded Alice audiobook, bookmarks/progress, and the EPUB fixture remain available for inspection. The first source-submitted Alice/Tolkien preparations may remain in TorBox/background preparation; existing provider content was not deleted. Only the opt-in diagnostic test and these QA artifacts were added to the repository. Production bugs listed above remain unfixed.
