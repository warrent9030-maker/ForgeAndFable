# Next steps after defect repair

These are recommendations from source review and emulator QA, not measured speedup claims. Keep credentials, signed URLs, and reading/listening history out of profiling artifacts.

## Suggested order

1. Add release-build performance measurements on a physical mid-range Android phone: cold/warm startup, Home/Library scrolling with a large fixture library, source search, and time from Play to audible playback. Record medians and tail latency, plus frame timing. Separate provider/network wait from local UI work. Use [Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview) and then generate/measure [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview) for those journeys. Debug emulator timings do not establish release performance.
2. Bound and deduplicate cover enrichment. `BookDetailViewModel.enrichCoverArt` launches one coroutine/request for every result without a cover, then repeatedly maps the entire source list as answers arrive. Fetch visible/top-ranked candidates first, share in-flight lookups by normalized title/author/region, use a small concurrency limit, and cache bounded metadata results. Measure request count, time until sources are usable, and scrolling frame times.
3. Throttle the download summary notification. `DebridDownloadRetryWorker.notifyDownloadProgress` throttles individual notifications and Room progress writes, but calls `notifySummary` on every chunk; `DownloadNotificationManager` builds/posts a notification each time. Move summary refresh onto a shared throttle, always emitting state transitions and completion. Preserve prompt cancellation checks. This should reduce notification/Binder work during transfers; measure throughput and CPU before claiming a gain.
4. Make network cancellation reach the underlying call. `ScraperEngine` wraps blocking `execute()` in `Dispatchers.IO`; cancelling the coroutine does not explicitly cancel its OkHttp call. Use a cancellation-aware bridge, close responses on cancellation races, and preserve `CancellationException` through repository result wrappers. Verify rapid search changes stop obsolete requests instead of consuming connection slots and provider quota.
5. Implement true partial-download resume as a separate reliability feature. Today pause preserves the database state but deletes temporary bytes. Use durable transfer identity and validated HTTP Range/If-Range support, handle servers returning 200 or changed content safely, refresh expired provider URLs without persisting them, and coordinate startup cleanup with paused transfers. Test pause, process death, changed ETag, no Range support, and cancellation. This can save substantial transfer time/data for large books; it requires more than retaining a `.part` file.

## Follow-up quality work

- Exercise physical Bluetooth/headphone controls, Android Auto/DHU, long background playback, network transitions, and sleep-timer expiry.
- Finish live PDF/MOBI, Real-Debrid, multipart download, and manual backup/restore coverage using controlled fixtures.
- Improve preparation feedback: keep status/cancel next to the selected source and show the full background-preparation message.
- Clarify edited versus saved provider credentials: a successful connection test should explain whether the tested value is saved.
- Repair old incorrect metadata through an explicit review/edit flow. Do not silently overwrite user-edited titles or authors. New import parsing cannot unambiguously infer every filename convention.
- If large-library traces show Room/list processing dominates, evaluate paged queries and FTS with representative fixtures before introducing a schema migration. Existing `%query%` searches and full-library observations are candidates, not proven bottlenecks at the current library size.

No backend, analytics service, or telemetry is needed for these improvements.
