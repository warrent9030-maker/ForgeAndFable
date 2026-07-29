# Fix Audiobook Streaming Implementation Plan

> **For Claude:** REQUIRED SUB-SKILL: Use `superpowers:executing-plans` (or `subagent-driven-development`) to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Make stream-first audiobook playback work for real TorBox/Real-Debrid library items — especially multi-file chaptered releases — with clear failure messaging and reliable mid-playback URL refresh.

**Architecture:** Keep the existing stream-first stack (`AudiobookPlaybackCoordinator` → `DefaultAudiobookStreamResolver` → `ForgePlayerManager` + one-shot refresh). Fix the production identity/eligibility gaps that block multipart debrid items, align Real-Debrid multipart resolution with stored part order, relax duration gating the same way local playback already does, and surface typed errors to Library/Detail UI.

**Tech Stack:** Kotlin, Media3/ExoPlayer, Hilt, Room (`LibraryItemEntity`), existing TorBox/Real-Debrid repositories, JUnit unit tests.

---

## Investigation summary (root causes)

Streaming architecture is largely wired and unit-tested for the **happy single-file** path. Production multipart debrid audiobooks are broken in multiple places:

| Rank | Defect | Evidence |
|------|--------|----------|
| 1 | Multipart stream requires positive `localPartDurationsMs`, but debrid import/download never writes that field | `DefaultAudiobookStreamResolver.playable` rejects multipart without durations; only `ImportLocalFilesUseCase` writes durations |
| 2 | Detail UI `isStreamEligible` requires `torBoxFileId` / `realDebridFileId`, but grouped audiobooks set those to `null` and put IDs in `torBoxAudioParts` | `TorBoxRepository` / `RealDebridRepository` multipart mapping; `BookDetailViewModel.isStreamEligible` |
| 3 | Real-Debrid multipart gateway builds synthetic `name = "part-$id"`, then `audioParts()` re-sorts by natural name — can reorder vs stored file IDs and fail the exact-order check | `RepositoryRealDebridAudioGateway.resolveMultipart`; resolver L181–184 |
| 4 | Opaque UX: library always shows `"Unable to play audiobook"`; provider exceptions become `"Unable to resolve audiobook audio."` | `LibraryPlaybackController`; `catchingProviderFailure` |
| 5 | Secondary reliability: `WAKE_MODE_LOCAL`, refresh only on 401/403/404, no device smoke verification | `ForgePlayerManager`; SDD Task 11 |

**What likely already works:** single-file TorBox/RD with non-null file ID + token; direct HTTPS audio URLs with known extension/format; local download-first playback.

```mermaid
flowchart TD
  A[Play / Stream] --> B[AudiobookPlaybackCoordinator]
  B --> C{STREAM_FIRST?}
  C -->|yes| D[DefaultAudiobookStreamResolver]
  D --> E{Multipart?}
  E -->|yes + no durations| F[ResolutionFailed - BROKEN TODAY]
  E -->|yes + null fileId| G[UI disables Stream - BROKEN TODAY]
  E -->|single file OK| H[HTTPS URLs + refreshDescriptor]
  H --> I[ForgePlayerManager / ExoPlayer]
```

---

## Scope / Acceptance Criteria

### Must work

- Detail **Stream** enabled for TorBox/RD multipart items that have `torBoxAudioParts` with valid file IDs (even when top-level `*FileId` is null).
- Library play and Detail stream for multipart debrid items resolve URLs and start ExoPlayer without requiring pre-known `localPartDurationsMs`.
- Real-Debrid multipart resolves in the **requested file-ID order**, not synthetic-name sort order.
- Stream failures show a useful typed message (provider unavailable, no playable audio, duration/metadata, resolution failure) instead of a single generic snackbar.
- Existing single-file TorBox/RD streaming and local download-first paths keep working.
- Unit tests cover the production entity shape (null `*FileId`, populated parts, null durations).

### Explicit non-goals for this pass

- Full ExoPlayer instrumentation / device UI smoke (nice-to-have follow-up).
- Persisting signed CDN URLs.
- Changing default delivery preference away from `STREAM_FIRST`.
- Broad player UI redesign.

---

## Task 1: Eligibility for multipart debrid sources

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/detail/BookDetailViewModel.kt` (`isStreamEligible`)
- Modify: `app/src/test/java/com/forgeandfable/ui/screens/detail/AudiobookSourceActionPolicyTest.kt` (or add focused eligibility tests)
- Possibly share helper used by recommendation filtering

- [ ] **Step 1: Write failing tests**

  Cases:
  - TorBox multipart: `torBoxTorrentId` set, `torBoxFileId == null`, `torBoxAudioParts` with ≥2 parts → eligible
  - Real-Debrid multipart: `realDebridTorrentId` set, `realDebridFileId == null`, parts present → eligible
  - TorBox with neither file ID nor parts → not eligible
  - Single-file TorBox with `torBoxFileId` → still eligible

- [ ] **Step 2: Run tests — expect FAIL**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest --tests '*AudiobookSourceActionPolicy*' --tests '*StreamEligib*'
```

- [ ] **Step 3: Implement eligibility**

  Treat as stream-eligible when:
  - TorBox: `torBoxTorrentId != null` AND (`torBoxFileId != null` OR decoded `torBoxAudioParts` has ≥1 valid ID)
  - Real-Debrid: non-blank `realDebridTorrentId` AND (`realDebridFileId != null` OR parts with Real-Debrid provider IDs)
  - Direct HTTP: unchanged (URL + streamable format)

- [ ] **Step 4: Run tests — expect PASS**

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/forgeandfable/ui/screens/detail/BookDetailViewModel.kt app/src/test/java/com/forgeandfable/ui/screens/detail/
git commit -m "fix(stream): enable Stream for multipart debrid library items"
```

---

## Task 2: Allow multipart resolve without pre-known durations

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/domain/player/DefaultAudiobookStreamResolver.kt`
- Modify: `app/src/test/java/com/forgeandfable/domain/player/DefaultAudiobookStreamResolverTest.kt`
- Modify: `app/src/test/java/com/forgeandfable/domain/player/AudiobookStreamingHttpIntegrationTest.kt` if needed
- Review: `ForgePlayerManager` metadata probe already fills `partDurationsMs` after prepare when empty (L995–998) — reuse that path

- [ ] **Step 1: Write failing tests**

  Production-shaped fixtures:
  - TorBox multipart item: parts encoded, `torBoxFileId = null`, `localPartDurationsMs = null` → `Playable` with N URLs and empty or zero-padded durations (match local coordinator behavior)
  - Same for Real-Debrid
  - Keep existing test that **malformed** duration lists (wrong length when present) still fail

- [ ] **Step 2: Run tests — expect FAIL** (current code returns `ResolutionFailed("Multipart audiobook duration metadata is unavailable.")`)

- [ ] **Step 3: Implement**

  Change `playable` / `alignedDurations` so multipart may proceed with empty or all-zero durations when metadata is unknown, matching `AudiobookPlaybackCoordinator.localMultipart` (allows empty durations). Prefer:
  - If durations missing: pass `List(N) { 0L }` or empty list consistently with what `ForgePlayerManager.loadAndPlay` expects for progressive discovery
  - If durations present but wrong length / mixed invalid: still `ResolutionFailed` or `NoPlayableAudio`

  Confirm book-wide seek: until metadata arrives, seek may be limited to part 0 — acceptable; document in test comments.

- [ ] **Step 4: Run resolver + coordinator + streaming HTTP tests — expect PASS**

- [ ] **Step 5: Commit**

```bash
git commit -m "fix(stream): allow multipart stream without localPartDurationsMs"
```

---

## Task 3: Fix Real-Debrid multipart resolve order

**Files:**
- Modify: `RepositoryRealDebridAudioGateway` in `DefaultAudiobookStreamResolver.kt` and/or `RealDebridRepository.resolveGroupedAudioDownloadUrls`
- Modify: `DefaultAudiobookStreamResolverTest.kt` / HTTP integration tests

- [ ] **Step 1: Write failing test**

  Request file IDs `[3, 1, 2]` where natural sort of `"part-1","part-2","part-3"` would reorder. Assert returned resolutions preserve request order and `fileId` list equals input.

- [ ] **Step 2: Run — expect FAIL or flaky `NoPlayableAudio`**

- [ ] **Step 3: Implement**

  Prefer one of:
  1. Gateway resolves each `fileId` via `resolveSingle` in request order (simplest, preserves order), or
  2. `resolveGroupedAudioDownloadUrls` matches by ID and returns in request order without re-sorting synthetic names

  Do **not** rely on `name = "part-$id"` for ordering.

- [ ] **Step 4: Tests PASS**

- [ ] **Step 5: Commit**

```bash
git commit -m "fix(stream): preserve Real-Debrid multipart file ID order"
```

---

## Task 4: Surface typed stream failure messages

**Files:**
- Modify: `LibraryPlaybackController` in `LibraryViewModel.kt` (failure → snackbar mapping)
- Modify: detail stream error path in `BookDetailViewModel` / presenters if similarly generic
- Modify: `LibraryPlaybackControllerTest`, `SourceErrorPresenterTest` as applicable
- Optional: keep sanitizing secrets in `catchingProviderFailure`, but map `AudiobookPlaybackResult` / `AudiobookStreamResult` subtypes to distinct user strings

- [ ] **Step 1: Failing tests for message mapping**

  - `ProviderUnavailable("TorBox")` → message mentions TorBox / connect in Settings
  - `NoPlayableAudio` → distinct from generic
  - `ResolutionFailed(reason)` → show safe reason when present
  - Never include tokens or signed URLs

- [ ] **Step 2: Implement mapping; run tests**

- [ ] **Step 3: Commit**

```bash
git commit -m "fix(stream): show typed audiobook stream failure messages"
```

---

## Task 5: Streaming reliability hardening (secondary)

**Files:**
- Modify: `ForgePlayerManager.kt` wake mode
- Optionally: `StreamPlaybackErrorPolicy` if expanding refresh triggers is justified
- Tests: policy unit tests if policy changes

- [ ] **Step 1:** Change ExoPlayer wake mode from `WAKE_MODE_LOCAL` to `WAKE_MODE_NETWORK` for streaming sessions (or always, if local files are unaffected safely).
- [ ] **Step 2:** Verify refresh still one-shot on 401/403/404; do **not** expand to all IO errors in this pass unless a clear case appears.
- [ ] **Step 3:** Commit

```bash
git commit -m "fix(stream): use network wake mode for audiobook playback"
```

---

## Task 6: Verification gate

- [ ] **Step 1: Full unit tests**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:testDebugUnitTest
```

- [ ] **Step 2: Compile / lint targeted modules**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew :app:compileDebugKotlin :app:lintDebug
```

- [ ] **Step 3: Manual checklist (device, when available)**

  1. Stream-first default; single-file TorBox/RD play from Library and Detail
  2. Multipart TorBox/RD: Stream button enabled; playback starts without prior download
  3. Force token missing → Settings-oriented error, no silent download
  4. Background play for ≥2 minutes (wake mode)
  5. Optional: expire URL / 403 once → one refresh succeeds

- [ ] **Step 4: Final commit if needed + update this plan checkboxes**

---

## Suggested implementation order

1. Task 1 (eligibility) — unblocks UI
2. Task 2 (durations) — unblocks resolve
3. Task 3 (RD order) — unblocks RD multipart
4. Task 4 (messages) — diagnose remaining edge cases
5. Task 5 (wake mode) — reliability
6. Task 6 (full verification)

Tasks 1–3 are the load-bearing fix for “streaming doesn’t work.” Tasks 4–5 improve operability.

---

## Out of scope follow-ups

- Persist `localPartDurationsMs` after first successful stream prepare (improves seek restore)
- Device/emulator smoke automation (SDD Task 11 debt)
- Custom ExoPlayer HTTP data source with `User-Agent` / redirect parity vs download stack
- Library ranked alternate candidates (currently `emptyList()` from library play)
