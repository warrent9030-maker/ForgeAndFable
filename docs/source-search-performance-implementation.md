# Source search and download performance implementation

This note records the implementation and completed local validation. Physical-device performance and the wider live-provider matrix remain follow-up work.

## Source search

Each source search makes the exact title-and-author request first. When that successful request has no usable result for the requested media type, the source may receive one title-only request. The overall search is bounded to two first-page HTTP attempts and a shared 30-second deadline. Normalization avoids repeating equivalent queries, and blank or nonmeaningful titles do not trigger a fallback.

Authorization failures, rate limits, provider failures, and timeouts remain errors; they do not become empty results or trigger the broader request. The broader result set keeps its real confidence, edition, language, and media-type distinctions. Ambiguous or unrelated broader results are excluded from automatic playback and download. Manual query editing and retry remain available.

The live multi-contributor Dune case produced 26 usable audiobook results in 15,424 ms after the title fallback. This is evidence for the fallback path, not a fixed-result-count guarantee. Manual emulator testing also confirmed the editable query, Retry action, and broader-match explanation; [screenshot](qa/2026-09-05/source-fallback.png).

## Cover enrichment

Cover enrichment is limited to the 24 highest-ranked candidates, four shared concurrent requests per detail model, and a bounded 64-entry cache with a 15-minute lifetime. Work is deduplicated by normalized title/author/region, updates are batched, and obsolete work is cancelled when the book or search generation changes. Signed URLs and transient lookup failures are not cached. A live waiter can retry when the original shared lookup owner is cancelled. Scraper cancellation covers the underlying HTTP call and response body.

## Download notifications

Download summary state is process-wide in `DownloadSummaryState`, shared by worker instances, and delivered through a one-second throttle. Start, pause, cancellation, failure, completion, and retirement transitions force delivery. Item progress and durable Room progress writes retain their existing bounded behavior.

## Durable partial download resume

Transfer identities are stable and contain library identity, source, provider, provider source type, torrent identity, and file identity. They contain no signed URL, bearer token, or mutable filename. Partial files live in managed private downloads storage; validator sidecars are private and atomically updated.

Resume sends `Range` with `If-Range` only when a strong ETag or valid Last-Modified validator is available. A response is appended only for a strict, matching `206 Content-Range` whose start, end, total, validator, and body length agree. A `200` response safely restarts from byte zero. A `416` response finalizes only when the stored validator, total length, and managed partial file agree; otherwise the partial is cleared and the bounded retry path is used. Cancellation calls the underlying OkHttp call and preserves a paused/process-death partial. Durable cancellation removes identity-matched partials while holding the existing download lock.

Cold-start cleanup retains partials for eligible queued, waiting, ready, downloading, and paused rows. Failed rows remain available for manual retry and their partials are retained for that retry path. Orphan partials and sidecars are removed, while active transfer paths are protected.

The controlled force-stop evidence showed 8,192 bytes surviving interruption and the full 1,048,576-byte payload resuming through a refreshed URL. The final device suite reported 40 tests, including three opt-in skips, so 37 tests executed and passed. Live TorBox authentication, queue parsing, cached-torrent recognition, and an HTTPS `206` response containing audio bytes also passed.

## Measurement and validation status

The performance benchmark flavor uses application ID `com.forgeandfable.benchmark`, a 500-item fixture, a local 30-second WAV, and controlled source parsing. Physical-device startup, scrolling, throughput, CPU, frame-time, and tail-latency metrics are not available in this environment.

Benchmark fixtures use deterministic insertion order, reset the activity task before each journey, and stop playback before subsequent measurements. Review during repeated profile runs identified a playback-state consistency risk during persisted restoration. Player setup now explicitly applies `playWhenReady` and publishes actual `isPlaying` state after preparation, so a paused restore cannot inherit an earlier play request. A separate benchmark failure was traced to stale accessibility nodes: the rendered app was playing correctly. The benchmark refreshes the accessibility cache while observing playback transitions.

The latest unit-test run passed 1,020 tests, including source request bounds and error behavior, cancellation, recommendation safety, cover concurrency/cache behavior, notification retirement/throttling, and resume protocol cases. Baseline profile generation passed and produced 34,107 measured rules in `app/src/main/baseline-prof.txt`; zero rules reference benchmark fixture classes or test frameworks. Release APK/AAB packaging and R8 passed, and the release APK contains compiled `baseline.prof`/`baseline.profm` assets. Debug and release lint each report zero errors and seven existing warnings. All five emulator Macrobenchmark smoke journeys passed: cold startup, warm startup, library scrolling, local playback, and controlled source parsing.

Three Luna agents implemented the source, transfer, and performance areas. Integration review corrected cancellation, range validation, lifecycle notifications, recommendation safety, and benchmark reliability issues. The final review found no remaining production blocker. See [next steps](qa/2026-09-05/NEXT-STEPS.md) for physical-phone measurements, a source-query beta, and live-CDN resume coverage.

A separate five-iteration cold-start run also passed with `CompilationMode.Partial(BaselineProfileMode.Require)`, confirming that the generated profile can be installed and used. These runs validate the emulator harness and profile integration; they do not establish a physical-device percentage speedup.
