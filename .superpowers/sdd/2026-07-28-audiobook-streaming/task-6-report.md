# Task 6 Report: Safe Playback Descriptor and One-Shot URL Refresh

## Result

Implemented Task 6.

## Changes

- Added `StreamPlaybackErrorPolicy` using Media3 1.3.1 exception types.
  - Refresh is eligible only for HTTP 401, 403, or 404 source failures.
  - A durable refresh descriptor and registered handler are required.
  - The retry gate permits one refresh attempt per explicit playback request.
  - Generic I/O and decoder failures do not refresh.
- Extended playback descriptors with secret-free durable provider identity.
  - Remote HTTP(S) URLs are stripped during serialization.
  - Signed/query-bearing cover URLs are not persisted.
  - Older descriptors decode with safe defaults.
  - Local paths/URIs remain restorable; legacy remote URLs are not restoration authority.
- Wired resolver refresh through `AudiobookPlaybackCoordinator` into `ForgePlayerManager`.
- On an eligible player error, the manager captures the current book-wide position, refreshes once, reloads the aligned playlist, and seeks back to that position.
- Ensured coordinator initialization occurs before application playback restoration.
- Added focused policy, descriptor privacy/compatibility, and coordinator descriptor-forwarding tests.

## Verification

Environment:

- `JAVA_HOME=C:/Users/Warren/.forge-tools/jdk17/jdk-17.0.19+10`
- `ANDROID_HOME=C:/Users/Warren/.forge-tools/android-sdk`
- `ANDROID_SDK_ROOT=C:/Users/Warren/.forge-tools/android-sdk`

Passed:

```text
./gradlew testDebugUnitTest \
  --tests '*StreamPlaybackErrorPolicyTest' \
  --tests '*PlaybackDescriptor*' \
  --tests '*AutoPlaybackResolverTest' \
  --tests '*AudiobookPlaybackCoordinatorTest' \
  compileDebugKotlin

BUILD SUCCESSFUL
```

Also passed `git diff --check`.

Gradle emitted the pre-existing `local.properties` `sdk.dir` warning, but used the supplied Android SDK environment and completed successfully.

## Self-review

- Retry state is set before asynchronous resolution and is not reset by buffering/readiness transitions.
- Internal refresh reload and cold restore bypass explicit-playback retry reset.
- The captured position uses the existing multipart `BookTimeline` conversion.
- Refresh failures stop without recursively reloading or retrying.
- No UI, detail, library, car behavior, or unrelated dirty files were changed for Task 6.

## Review Repair Results (2026-07-28)

- Coordinator now forwards the exact `Playable.refreshDescriptor` through `PlaybackCall`; added exact-source forwarding coverage.
- Replaced manager retry bookkeeping with `StreamRefreshSessionController`: every explicit load owns a monotonically increasing generation, cancels prior refresh work, resets the one-shot retry gate, and validates generation plus descriptor identity before accepting refresh completion. Refresh reloads preserve generation and retry state; cancellation checks use `ensureActive()`.
- Added controller tests for repeated errors, explicit-only reset, stale in-flight completion, descriptor ownership, single/multipart position inputs, and failed-refresh non-recursion.
- Made startup wiring explicit via `AudiobookPlaybackCoordinator.initialize()`, invoked before persisted playback restoration, with focused initialization coverage.
- Remote restore now treats malformed/unknown durable identities and provider refresh failures as unusable and clears the persisted descriptor, avoiding repeated provider calls or local fallback. Legacy local descriptors still restore local/content URIs; legacy remote URLs are not authoritative.
- Added an actual `PlaybackDescriptorStore` persistence test using an in-memory `SharedPreferences` implementation. Persisted descriptors exclude all HTTP(S) media/cover URLs and signed/token query material; no playback URL or token logging was added.
- Preserved exact Media3 HTTP 401/403/404 classification and generic I/O/decoder rejection.

Repair verification:

```text
JAVA_HOME=C:/Users/Warren/.forge-tools/jdk17/jdk-17.0.19+10
ANDROID_HOME=C:/Users/Warren/.forge-tools/android-sdk
./gradlew testDebugUnitTest --tests '*StreamRefreshSessionControllerTest' --tests '*PlaybackDescriptorStoreTest' --tests '*AudiobookPlaybackCoordinatorTest' --tests '*StreamPlaybackErrorPolicyTest' --tests '*AutoPlaybackResolverTest' compileDebugKotlin

BUILD SUCCESSFUL in 48s
```

`git diff --check` also passed. Unrelated `AutoPlaybackResolverTest.kt` remained untouched and unstaged.

## Concurrency Repair (2026-07-28)

- Added immutable `PendingPlaybackLoad`; resolver output and all manager shared playback fields are now published together inside one Main-confined transaction after an owner-generation check. Stale explicit-load coroutines cannot mutate descriptor, timeline, metadata, state, or playlist.
- Replaced split refresh eligibility/claim with synchronized atomic `claimRefresh`, preserving one retry per explicit load and generation/descriptor ownership checks.
- Remote restore catches ordinary resolver exceptions, clears unusable persisted descriptors, and rethrows coroutine cancellation.
- Focused controller/coordinator/descriptor/policy tests plus `compileDebugKotlin` passed with JDK 17; `git diff --check` passed.

## Final Atomic Publication Patch (2026-07-28)

Environment:

```text
JAVA_HOME=C:/Users/Warren/.forge-tools/jdk17/jdk-17.0.19+10
ANDROID_HOME=C:/Users/Warren/.forge-tools/android-sdk
ANDROID_SDK_ROOT=C:/Users/Warren/.forge-tools/android-sdk
```

Initial focused controller run exposed the incomplete test declaration/import and failed during `:app:compileDebugUnitTestKotlin` with:

```text
StreamRefreshSessionControllerTest.kt:95:38 Unresolved reference 'launch'.
StreamRefreshSessionControllerTest.kt:98:36 Suspension functions can only be called within coroutine body.
BUILD FAILED in 30s
```

After repairing the test, the required verification command was:

```text
./gradlew testDebugUnitTest --tests '*StreamRefreshSessionControllerTest' --tests '*PlaybackDescriptorStoreTest' --tests '*AudiobookPlaybackCoordinatorTest' --tests '*StreamPlaybackErrorPolicyTest' compileDebugKotlin

BUILD SUCCESSFUL in 50s
28 actionable tasks: 10 executed, 18 up-to-date
Configuration cache entry reused.
```

`git diff --check` exited 0 with no whitespace errors. Gradle emitted the pre-existing invalid `local.properties` `sdk.dir` warning and successfully used the supplied Android SDK environment.

Final review confirmed that shared playback fields, ExoPlayer playlist mutation, playback state, descriptor persistence, and ticker start publish within one Main-confined transaction after generation ownership validation. A newer explicit load invalidates the generation and cancels its registered refresh job before stale reload publication. The focused cancellation test launches a real child `Job`, cancels it through `StreamRefreshJobOwner.cancelForExplicitLoad()`, awaits cancellation/finalization, and asserts that post-cancellation reload code was not reached. `AutoPlaybackResolverTest.kt` was neither touched nor staged by this patch.
