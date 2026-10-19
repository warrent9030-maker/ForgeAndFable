# Next steps after defect repair

These are recommendations from source review and emulator QA, not measured speedup claims. Keep credentials, signed URLs, and reading/listening history out of profiling artifacts.

## Suggested order

The source fallback, bounded cover enrichment, shared notification throttle, HTTP cancellation, durable partial resume, and benchmark/profile infrastructure are now implemented. See [the implementation evidence](../../source-search-performance-implementation.md) for the current validation status.

1. Run the supplied benchmark journeys on a physical mid-range Android phone. Compare no compilation with the required Baseline Profile mode using the commands in `BUILD.md`. Record cold/warm startup medians and tail latency, large-library frame times, and Play-to-audible timing. The supplied UI observation includes automation delay; controlled source parsing excludes provider network delay. Emulator results cannot establish a release speedup.
2. Run a small Android beta focused on real source queries: single authors, multiple contributors, long subtitles, audiobook/ebook filtering, and manual selection of broader editions. Confirm the fallback explanation is understandable and unrelated editions never start automatically.
3. Exercise resume against live TorBox and Real-Debrid CDNs with user-selected files: pause/restart, network changes, expired URLs, multipart transfers, and cancellation. Controlled byte/range and force-stop tests passed; real CDN validator behavior still needs representative coverage.
4. Measure cover-request count, time until results are usable, notification calls, CPU, and transfer throughput independently. Tune the current four-request concurrency, 24-candidate limit, and one-second summary interval only when traces justify a change.

## Follow-up quality work

- Exercise physical Bluetooth/headphone controls, Android Auto/DHU, long background playback, network transitions, and sleep-timer expiry.
- Finish live PDF/MOBI, Real-Debrid, multipart download, and manual backup/restore coverage using controlled fixtures.
- Improve preparation feedback: keep status/cancel next to the selected source and show the full background-preparation message.
- Clarify edited versus saved provider credentials: a successful connection test should explain whether the tested value is saved.
- Repair old incorrect metadata through an explicit review/edit flow. Do not silently overwrite user-edited titles or authors. New import parsing cannot unambiguously infer every filename convention.
- If large-library traces show Room/list processing dominates, evaluate paged queries and FTS with representative fixtures before introducing a schema migration. Existing `%query%` searches and full-library observations are candidates, not proven bottlenecks at the current library size.

No backend, analytics service, or telemetry is needed for these improvements.
