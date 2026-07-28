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
