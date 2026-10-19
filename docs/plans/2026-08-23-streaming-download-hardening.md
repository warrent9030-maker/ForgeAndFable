# Streaming and download hardening

Written 23 August 2026. Self-contained brief — no prior conversation needed.

## Symptom

Starting a stream for a magnet-backed book leaves the detail screen sitting on
**"Waiting for TorBox…"** indefinitely. It never resolves into either playback or a
usable error.

## Root cause

Not a transient provider problem. Two defects combine.

### 1. Every failure collapses into one misleading message

`BookDetailDebridStreamCoordinator.prepareTorBoxStream` has **ten separate
`return null` paths** (lines 120, 122, 123, 145, 154, 163, 191, 202 and the
Real-Debrid twin at 210–285). The caller,
`BookDetailViewModel.playMagnetStream` (~line 394), turns *any* null into:

```kotlin
AudiobookStreamResult.ResolutionFailed(streamCoordinator.debridStreamFailureMessage())
```

and `debridStreamFailureMessage` (`BookDetailDebridShared.kt:57`) can only ever
return **two** strings:

- `TORRENT_SOURCE_NEEDS_DOWNLOAD` — "Enable TorBox or Real-Debrid in Settings…"
- `DEBRID_STREAM_STILL_PREPARING` — "Debrid is still preparing this torrent. Tap Stream again in a moment."

So all of these are indistinguishable to the user, and five of the six are told to retry:

| Actual cause | Shown |
|---|---|
| Genuinely still preparing | "still preparing" |
| Timed out (60 polls × 5 s = **5 minutes**) | "still preparing" |
| `TorBoxReadiness.Failed` — provider said the torrent failed | "still preparing" |
| `readiness.files.isEmpty()` | "still preparing" |
| `DownloadContentSelection.Incompatible` — no playable audio | "still preparing" |
| Torrent never accepted | "still preparing" |

`TorBoxReadiness.Failed -> return null` (line 145) is the worst: the provider has
explicitly reported failure and the app discards that and advises a retry that
cannot succeed.

### 2. The waiting message is never cleared

`sourceActionMessage` is last set to "Waiting for TorBox to finish preparing…"
inside the poll loop and is **not reset on any exit path**. When the loop gives up,
the UI keeps showing the waiting text. That is why it reads as hung rather than failed.

### Relevant constants (`BookDetailDebridShared.kt:32`, coordinator `297`)

```
TORBOX_POLL_ATTEMPTS          = 24   (×5 s = 2 min)
TORBOX_STREAM_POLL_ATTEMPTS   = 60   (×5 s = 5 min)   // used when not known-cached
REAL_DEBRID_POLL_ATTEMPTS     = 12   (×5 s = 1 min)
REAL_DEBRID_STREAM_POLL_ATTEMPTS = 36 (×5 s = 3 min)
TORBOX_POLL_DELAY_MS          = 5_000
```

Preparation only advances while the user stays on the detail screen; navigating away
abandons it.

## Plan

### Tier 1 — make failures truthful (recommended first)

Replace the nullable return with a typed result, e.g.

```kotlin
sealed interface DebridStreamPreparation {
    data class Ready(val item: LibraryItemEntity) : DebridStreamPreparation
    data object StillPreparing : DebridStreamPreparation      // genuine, retry helps
    data object TimedOut : DebridStreamPreparation
    data class ProviderFailed(val reason: String?) : DebridStreamPreparation
    data object NoPlayableFiles : DebridStreamPreparation
    data object NotConfigured : DebridStreamPreparation
}
```

Then:

- one distinct, actionable message per case — retry only where retrying can work;
  "download instead" where streaming cannot; "this torrent is dead" where it is
- **clear `sourceActionMessage` on every exit path**
- keep the existing two constants for the cases they genuinely describe

Pattern to follow: `SourceErrorPresenter`
(`ui/screens/detail/SourceErrorPresenter.kt`) already does ordered categorisation
with per-category messages, and was recently corrected for a closely related
mis-categorisation (credential errors surfacing as "no results", PR #57). Mirror
its shape rather than inventing a second scheme. Note its `categoryFor` is an
**ordered** `when` — order matters.

Tests: `app/src/test/java/com/forgeandfable/ui/screens/detail/` already holds
`SourceErrorPresenterTest`. Add a coordinator-level test per failure case. Prefer
pure policy objects for the decision logic so they stay unit-testable, matching
the `Car*Policy` / `DownloadContentSelectionPolicy` style used elsewhere.

### Tier 2 — stop blocking on a foreground poll

Move preparation into a worker so it survives navigation, can poll past the 5-minute
cap for genuinely slow torrents, and notifies on ready. `DebridDownloadRetryWorker`
is the existing precedent for a long-running provider-polling worker.

### Tier 3 — same audit for downloads

`BookDetailDownloadCoordinator` has the same shape of silent nulls — see
"Waiting for TorBox to show queued item" (line ~496) and the Real-Debrid twin
(~655). Expect the same collapse of distinct failures into one stuck message.

## Files

| File | Why |
|---|---|
| `ui/screens/detail/BookDetailDebridStreamCoordinator.kt` | the ten null paths, both providers |
| `ui/screens/detail/BookDetailDebridShared.kt` | `debridStreamFailureMessage`, poll constants |
| `ui/screens/detail/BookDetailViewModel.kt` (~394) | collapses null into one message |
| `domain/player/AudiobookStreamFailureMessages.kt` | the two message constants |
| `ui/screens/detail/BookDetailDownloadCoordinator.kt` | Tier 3 |
| `data/repository/TorBoxRepository.kt` (~411) | `TorBoxReadiness` |
| `data/repository/RealDebridRepository.kt` (~192) | `RealDebridReadiness` |

## Open questions

1. On timeout, offer to keep preparing in the background, or fail cleanly and suggest
   downloading instead?
2. Should a `ProviderFailed` torrent be remembered so the same dead magnet is not
   retried silently?
3. Are the current timeouts right? Five minutes is long to block a screen but short
   for an uncached torrent — Tier 2 would make the question mostly moot.

## Context

Unrelated but live at time of writing: a closed-testing release (versionCode 4) is
staged in Play Console awaiting a foreground-service declaration video. Do not
renumber or rebuild that bundle as part of this work — next build is versionCode 5.

---

# Implementation note — 23 August 2026

Implemented on `feature/cached-source-preference`. Three findings corrected the
brief above; read this section in preference to the plan where they disagree.

## Corrections to the diagnosis

1. **"The waiting message is never cleared" was wrong on the main path.**
   `runStream` already cleared `sourceActionMessage` on Started, DownloadRequired
   and Failed. The single real leak was the `catch (_: Exception)` branch, which
   set an error without clearing the message. Fixed as a one-liner.

2. **The worse bug was that specific errors were being clobbered.**
   `submitTorBoxTorrent` wrote a real redacted provider error to
   `sourceActionError`, then returned null — and the caller overwrote it with the
   generic "still preparing". The app already knew the real reason and threw it
   away. Now carried through as `DebridStreamPreparation.SubmissionFailed`.

3. **Tier 3 was largely unnecessary.** `BookDetailDownloadCoordinator` already
   distinguished every case (provider failure, empty files, incompatible,
   transient error, queued) and already handed long waits to WorkManager. It was
   the model to copy, not a peer offender. Two genuine silent paths were closed:
   `DownloadContentSelection.Single` used `?.let`, so a file the provider no
   longer listed left the item parked in READY with no error, on both providers.

## What the symptom actually was

The user's sources were uncached on TorBox. The cache-preference machinery
existed but nothing fed it: `SourceTrustMapper` read cache state from
`DebridCacheHints.fromDescription`, i.e. text the *scraper* wrote, which only
exists if the scraper config sets `debridCachePath`. The live
`torBoxRepository.checkCached` was called in exactly one place — inside stream
preparation, after the source was already chosen — so the app learned a source
was uncached at the one moment that knowledge was useless. And
`SourceRecommendationPolicy` explicitly filtered `NOT_CACHED_LABEL` out of the
summary, hiding the one label that would have warned.

Critically: **an uncached magnet costs the same provider-side download whether
the user streams or downloads.** So "download instead" is not a faster
alternative and was dropped from the plan. What differed was durability — the
download wait survived navigation via WorkManager, the stream wait did not.

## Delivered

- **A. Live cache probe before ranking** — `BookDetailCacheProbe` checks magnet
  info-hashes when source results land, capped at 24 hashes / 6 concurrent.
  Failed lookups stay `UNKNOWN`, never `NOT_CACHED`.
- **B. Cache state on every row including the negative** — `CacheStateLabel`,
  three visually distinct states; `UNKNOWN` does not read as cached.
- **C. Cache-first ranking** — `DebridCacheState.waitRank` is a primary sort key
  ahead of score, for both stream and download since the wait is identical.
  `cacheScoreBoost` no longer double-counts across providers.
- **D'. Durable stream preparation** — schema **v29** adds
  `stream_prepare_torrent_id` / `_provider` / `_started_at`;
  `DebridStreamPrepareWorker` carries the wait in the background and notifies on
  ready; re-entry rejoins rather than re-submitting. `downloadStatus` stays NONE
  throughout, so none of it reads as a pending device download.
- **E. Cancel and honest progress** — Cancel button plus a ticking elapsed time;
  foreground window cut from 5 minutes to ~60s.
- **Typed outcomes** — `DebridStreamPreparation` replaces the ten null returns;
  one message per case, and `allowsRetry` so a dead torrent gets no Retry button.
  `DEBRID_STREAM_STILL_PREPARING` and `debridStreamFailureMessage` are deleted.
- **Multi-file streaming** — `DownloadContentSelection.Choose` previously failed
  streaming outright. It now reuses the download path's picker via
  `PendingFileChoiceIntent`.

## Open question 1 answered

Neither of the two options in the brief. The wait is unavoidable and identical
for both actions, so the fix was to make it survivable rather than to offer a
different action.

## Known limits

- Real-Debrid has no live cache check. `instantAvailability` is declared in
  `RealDebridApi` but was never called from production code, and its current
  usefulness is unverified. RD sources therefore fall back to description hints
  and usually rank `UNKNOWN`.
- The worker records its terminal reason in `downloadError`, but
  `downloadStateLabel` ignores `downloadError` on a `NONE`-status row, so that
  text is not currently surfaced anywhere. The ready-to-play notification is the
  live channel; surfacing the failure reason on re-entry is still open.
- TorBox `checkcached` is called one hash per request. If the API supports
  batching, that is a worthwhile follow-up.
