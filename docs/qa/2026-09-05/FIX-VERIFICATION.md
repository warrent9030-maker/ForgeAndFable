# Defect repair and verification

Three `gpt-5.6-luna` subagents implemented the fixes requested after [the initial QA report](REPORT.md). The parent reviewed and tightened the changes and owns the combined build/emulator verification. No account credentials were exported, no production database migration was added, and no existing user metadata was overwritten.

## Changes

| Initial defect | Repair |
| --- | --- |
| TorBox cached content reported uncached | Parse hash-keyed metadata/Boolean responses, matching hash metadata arrays, and legacy cache flags. Missing hashes and explicit false/null entries remain misses. |
| Home sends EPUBs to audio player | Route ebook actions to the reader; label them Read/Continue Reading; reject ebooks in the library playback entry point. Audiobooks retain their playback route. |
| Background sync sends empty searches | Sync queryless new-release/trending endpoints. Skip search-only sources without changing their health status. Preserve real browse errors and cancellation. |
| Incorrect imported metadata | Strip provider directory fragments, preserve unspaced title hyphens, conservatively recognize author-first filenames, and use EPUB package Dublin Core title/creator on new local imports. |
| Four navigation tests crash | Remember the test navigation controller and drive navigation on the UI thread. |

The parent additionally corrected mismatched-hash handling in array responses, explicit null cache flags, Android XML parser compatibility review, missing compilation imports, and regression test cleanup/coverage.

## Verification results

JDK 17, Pixel 6 API 35 emulator `emulator-5554`, debug application upgraded in place with `adb install -r`.

| Check | Result |
| --- | --- |
| Complete JVM suite | **979 passed**, no failures/errors/skips (previously 964) |
| Debug and instrumentation APK build | Passed |
| Complete device suite, live TorBox enabled | **37 passed**, no failures (previously 29 passed / 5 failed) |
| Live TorBox cache regression | HTTP 200, requested hash present, production cache result **true** |
| Live saved authentication and media range | Passed; HTTPS CDN returned HTTP 206 and bytes |
| Four previously crashing navigation tests | All passed in the combined suite |
| EPUB import device regression | Embedded title and creator read correctly through FileProvider/importer |
| Home Compose regressions | Hero ebook Read, recent ebook Read, and audiobook Play callbacks passed |
| Manual Home action | Read opened the actual EPUB WebView reader, visually rendered chapter text, and did not open the audio mini-player |
| Manual source sync | `SyncWorker done (manual): 0 ok, 0 failed, 2 skipped`; both configured sources retained Healthy status |
| Manual new local EPUB import | System picker import displayed **Forge QA Metadata Verified / Forge QA**, matching the package metadata rather than `ForgeQA-Fixed.epub` |

Evidence: [safe live/test output](fixed-test-results.txt), [Home opens reader](home-opens-reader-fixed.png), [embedded metadata displayed](epub-metadata-fixed.png). The manual import used a distinct content hash so existing-record deduplication did not mask the new-import path. That extra controlled fixture remains in the emulator for inspection. Playback is stopped and the app is open on Home.

Debug lint and release lint **passed**, each with zero errors and seven existing warnings. Release APK, AAB, and R8 tasks **passed**; release Kotlin compilation and minification ran for these changes. Lint analysis ran; unchanged report outputs were reused by Gradle. The final combined release/lint command completed successfully in 10m 10s. `git diff --check` passed.

## Limits

Filename parsing remains heuristic. Ambiguous title/author order cannot be inferred reliably for all filenames. Existing imported records retain their current metadata and can be edited explicitly; reimport deduplication may retain an older record. The fix applies metadata extraction to new EPUB imports.

The earlier report's other limitations—partial bytes lost on pause, preparation feedback placement, and Test versus Save credential clarity—are separate follow-up work. They are not claimed fixed here. See [next steps and performance recommendations](NEXT-STEPS.md).
