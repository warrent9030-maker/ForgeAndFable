# Forge & Fable source live check

Checked the emulator's saved **Forge & Fable Best Search - Audiobooks + Ebooks** configuration on 5 September 2026. The source is responding and returns both audiobook and ebook candidates. This does not establish that every edition is available or reproduce another user's configuration/network.

## Observations

- Sources → Test returned 10 results in the UI.
- Discover → Audiobooks → Dune / Frank Herbert → Sources displayed **2 Forge & Fable results**, including a cached M4B candidate. [Screenshot](source-dune-live.png).
- Discover → Ebooks → the DUNE record listing Brian Herbert, Kevin J. Anderson, Frank Herbert, Raúl Allén, Patricia Martín, and Bill Sienkiewicz completed with **0 results**. [Screenshot](source-dune-multiple-authors-empty.png).

The production `BookDetailViewModel.searchSources` concatenates title plus the full author string and filters the returned items by media type. It has no shorter-query fallback. The published release's source code uses the same query construction.

## Controlled query comparison

The opt-in `ForgeSourceLiveDiagnosticTest` uses the saved config, production scraper engine and Keystore secret store, public-host request protections, 30-second connect/read timeouts and the detail screen's 15-second coroutine deadline. It emits only aggregate counts, never config values, credentials or URLs. These are mapped candidates **before** detail-screen filtering/deduplication, so they differ from UI counts.

| Query | Audiobook candidates | Ebook candidates | Total | Elapsed |
| --- | ---: | ---: | ---: | ---: |
| test | 6 | 18 | 24 | 7.4 s |
| Dune | 27 | 93 | 120 | 8.4 s |
| Dune Frank Herbert | 5 | 6 | 11 | 6.1 s |
| DUNE Brian Herbert | 0 | 0 | 0 | 10.1 s |
| DUNE plus all six contributors | 0 | 0 | 0 | 8.2 s |
| Alice's Adventures in Wonderland Lewis Carroll | 2 | 5 | 7 | 7.8 s |

All six requests completed successfully in the final run, and every returned candidate had a nonblank remote link. No new stream/download was started. A preliminary diagnostic using OkHttp's shorter default 10-second read timeout had one title-only timeout; the final production-aligned run did not reproduce that timeout. Result counts varied between runs, so these are observations, not fixed expected assertions. The diagnostic's test success only means at least one request succeeded; it is not a universal availability assertion.

## Conclusion and follow-up

There is no evidence here of a completely broken source. There **is** a reproducible empty-result path for some catalogue metadata. Even the first contributor alone gave no results for the tested edition, so this is not solely caused by a long contributor list. Broader queries return other candidates; that does not prove the exact graphic/illustrated edition is available.

A bounded title-only fallback after an empty title/author search is worth implementing, with author/edition confidence retained and no automatic selection of unrelated editions. Also make the UI distinguish no match, provider failure, and timeout, and offer a query edit/retry action. Sources → Test checks the query `test`, so Healthy does not guarantee a particular book has matches. A query-only source does not populate the library simply by pressing Sync Now.

The latest GitHub release inspected was `v0.1.0-alpha.20260905.387` (commit `b7fec91`), published 5 September at 00:18 UTC. Its history diverges from this checkout (`c419343` plus local fixes); these tests do not certify that APK. At the time of this check, the prior repair work was uncommitted/unpublished. Get an affected user's exact app version, source URL/config (without secrets), book title/edition, and visible status before identifying their cause.

Only the opt-in diagnostic and QA artifacts were added during this check; production source was not changed.
