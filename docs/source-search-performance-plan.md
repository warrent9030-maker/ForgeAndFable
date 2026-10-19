# Source search reliability and performance plan

Status: **implemented and locally verified**. The implemented behavior and test/build evidence are recorded in [source-search-performance-implementation.md](source-search-performance-implementation.md). Physical-device performance measurements and the wider live-provider matrix remain follow-up work. The sections below preserve the original plan and rationale.

## 1. Recover useful results from overly restrictive source queries

### Evidence

Live testing of the saved Forge & Fable Best Search source returned 120 mapped candidates for `Dune`, 11 for `Dune Frank Herbert`, and zero for the catalogue edition's six-contributor query. `DUNE Brian Herbert` also returned zero. The source responds, but the app always searches with title plus the full author string and provides no broader fallback. Broad results do not establish availability of the exact requested edition. See [the source check](qa/2026-09-05/SOURCE-CHECK.md).

### Proposed behavior

1. Keep the current title-and-author request as the first attempt.
2. If it succeeds but leaves no usable candidates of the requested media type, make at most one title-only request to that source. Skip it when normalization makes the two queries identical or the title is blank/nonmeaningful.
3. Apply a single overall deadline and a two-request maximum per source search. Cancel both attempts when the user changes books or retries. Do not turn authorization failures, rate limits, outages, or timeouts into automatic broader searches.
4. Reuse deduplication, media filtering, title/author scoring, and generation checks. Broader matches must retain their real confidence and edition/language differences. Do not auto-play or auto-download an unrelated or ambiguous edition.
5. Explain the fallback: “No exact matches; showing broader title matches.” Offer an editable query and Retry. Keep “No matches,” “Provider unavailable,” and “Search timed out” distinct.
6. Clarify that Sources → Test checks a sample query and that Sync Now cannot populate the library from a search-only source.

### Implementation starting points

- `BookDetailViewModel.searchSources`: extract bounded query planning and orchestration instead of adding another nested request branch to the ViewModel.
- `SourceSearchProgress`, `SourceResult`, and `SourceErrorPresenter`: preserve per-source progress and distinguish fallback/miss/error states.
- `SourceTrustMapper` and source ranking: keep confidence and edition checks after a broader query.
- `ScraperEngine`: retain public-host/HTTPS policy, secret-store authentication, response limits, and cancellation behavior.

### Acceptance checks

- An exact hit makes one request; an empty exact result can make two; title-only initial queries are not repeated.
- Wrong-format-only results can trigger fallback; wrong-format fallback results remain excluded.
- 401/403/429/5xx failures do not trigger fallback or masquerade as empty success.
- Cancelling or switching titles prevents obsolete results from appearing or starting playback/downloads.
- Multi-contributor and subtitle-heavy fixtures cover the original empty-result case. Broader unrelated editions stay visibly low confidence.
- Verify audiobook and ebook flows in the app using controlled responses; live source checks remain opt-in and must not assert fixed result counts.

## 2. Reduce unnecessary work during search and downloads

These are code-review findings, not measured speedup claims. Establish release-build baselines and compare each change independently.

| Priority | Proposed improvement | Current cost | Acceptance/evidence |
| --- | --- | --- | --- |
| First | Throttle download summary notifications | `DebridDownloadRetryWorker.notifyDownloadProgress` throttles item notifications/Room writes but calls summary notification construction/posting for every received chunk. | Use one shared summary throttle (initially around one second); always deliver start/pause/cancel/failure/completion transitions. Measure notification calls, transfer throughput, and CPU. Preserve prompt cancellation checks. |
| First | Bound and deduplicate cover enrichment | `BookDetailViewModel.enrichCoverArt` starts a lookup for every candidate missing artwork and repeatedly maps the source list as results arrive. | Prioritize visible/top candidates, share in-flight title/author/region lookups, cap concurrency (start with four), and use a bounded cache. Batch UI updates. Measure request count, time until results are usable, and frame times. Do not cache signed media URLs. |
| First | Cancel obsolete HTTP calls | `ScraperEngine` wraps blocking OkHttp `execute()` in `Dispatchers.IO`; coroutine cancellation does not explicitly cancel the underlying call. | Use a cancellation-aware bridge that calls `Call.cancel()`, closes responses on cancellation races, and propagates `CancellationException`. Verify rapid query changes release obsolete calls and connection slots. Implement before adding source fallback requests. |
| Next | Profile startup and scrolling, then add Baseline Profiles | Debug emulator testing cannot identify release-device CPU/frame bottlenecks reliably. | Use Macrobenchmark on a physical mid-range phone: cold/warm startup, large-library scrolling, source search, and Play-to-playback timing. Record medians/tail latency and traces. Add Baseline Profiles for measured journeys and compare before/after. |
| Separate feature | Preserve partial bytes for true download resume | Pause preserves durable state but current transfer cleanup deletes partial files, causing a restart from byte zero. | Use stable transfer/file identity, Range/If-Range validation, safe handling of 200/206/416 and changed validators, expired-URL refresh, and startup cleanup aware of paused transfers. Test process death and cancellation without weakening locks, foreground execution, or managed-storage boundaries. |

Do not optimize large-library SQL or introduce a schema migration without representative traces. If queries dominate, evaluate paging and FTS separately. Existing debouncing, cache-probe limits, and throttled Room progress writes should be preserved.

## Delivery order

1. Cancellation-aware network requests and source fallback with controlled regression tests.
2. Summary-notification throttle and bounded cover enrichment, measured independently.
3. Physical-device benchmarks and Baseline Profiles.
4. True partial-download resume as a separately reviewed feature.

Keep the app local-first. No backend or analytics service is required; profiling artifacts must omit credentials, signed URLs, and user reading/listening history. Full physical-device/provider checks are listed in [next steps](qa/2026-09-05/NEXT-STEPS.md).

Official measurement references: [Macrobenchmark](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview), [Baseline Profiles](https://developer.android.com/topic/performance/baselineprofiles/overview).
