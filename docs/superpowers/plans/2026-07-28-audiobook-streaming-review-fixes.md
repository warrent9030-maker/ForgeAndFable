# Audiobook Streaming Review Fixes Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task.

**Goal:** Correct ranked stream fallback, car refresh identity propagation, direct URL eligibility, and multipart resume semantics with focused regression tests.

**Architecture:** Keep the coordinator as the preparation owner, carry refresh descriptors through the existing preparation result into car playback selection, and make resolver duration validation explicit. Preserve browse metadata-only items and unrelated dirty work.

**Tech Stack:** Kotlin, Media3, coroutines, JUnit, Gradle Android unit tests.

## Global Constraints

- Do not modify or commit unrelated dirty files.
- Do not change the browse metadata-only contract.
- Do not claim Android runtime verification.
- Commit only scoped production and test files.

### Task 1: Ranked candidate fallback

**Files:** Modify `AudiobookPlaybackCoordinator.kt`; test `AudiobookPlaybackCoordinatorTest.kt`.

- Add tests where ProviderUnavailable and ResolutionFailed candidates are followed by a playable lower-ranked candidate.
- Add an all-candidate-failure test asserting the final actionable failure and no premature local fallback.
- Implement ordered iteration that records actionable failures, continues for all non-playable results, uses local fallback only after every candidate fails, and returns the retained failure if local fallback is unavailable.

### Task 2: Car refresh descriptor propagation

**Files:** Modify `CarMediaSessionCallback.kt` and only any necessary player boundary; test the focused car controller/callback path.

- Extend `CarPlaybackSelection` with the prepared refresh descriptor/durable identity.
- Ensure `onSetMediaItems` returns selection data carrying the descriptor while `CarPlayableMediaPolicy` remains metadata-only for browse and playable MediaItems.
- Wire the existing coordinator/player preparation path so `ForgePlayerManager.loadAndPlay` receives the descriptor.
- Add a focused assertion that car preparation propagates the descriptor.

### Task 3: Direct URL eligibility

**Files:** Modify `DefaultAudiobookStreamResolver.kt`; test `DefaultAudiobookStreamResolverTest.kt`.

- Accept signed/opaque extensionless HTTP(S) URLs when `LibraryItemEntity.format` is a supported audio format including M4B.
- Reject extensionless generic pages and magnets for UNKNOWN/non-audio formats.
- Preserve existing extension and trusted provider metadata behavior.

### Task 4: Multipart duration/resume integrity

**Files:** Modify `DefaultAudiobookStreamResolver.kt`, `AutoPlaybackResolver.kt`, and if required the coordinator/player boundary; tests in resolver, auto playback, and coordinator suites.

- Add tests for absent/misaligned per-part durations.
- Never emit zero placeholders for multipart streams requiring book-wide position mapping.
- Retain aligned positive durations; otherwise return typed `NoPlayableAudio` or `ResolutionFailed` and ensure AutoPlaybackResolver does not claim a positive part mapping without valid durations.
- Verify refresh descriptors retain valid duration metadata and invalid metadata cannot produce a misleading selection.

### Task 5: Verification and scoped commit

- Run focused coordinator, resolver, car, player/refresh, HTTP, and AutoPlaybackResolver tests.
- Run full `testDebugUnitTest`, `compileDebugKotlin`, `lintDebug`, and `git diff --check` where feasible.
- Update only relevant existing task reports with truthful code-gate results; do not add Task 11 runtime claims.
- Review status and diff, stage only scoped production/test files, and commit.
