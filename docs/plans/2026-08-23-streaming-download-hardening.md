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
