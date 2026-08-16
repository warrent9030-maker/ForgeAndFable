# Building Forge & Fable

## Prerequisites

- JDK 17.
- Android SDK 36 and platform-tools.
- An Android device or emulator for instrumentation tests.
- Git.

The Gradle wrapper is committed and currently uses Gradle 8.14.5. Do not regenerate it as part of a normal build. Configure `local.properties` with the SDK path appropriate to the machine, or set `ANDROID_HOME`/`ANDROID_SDK_ROOT` for command-line builds.

## Local commands

From the repository root:

```bash
./gradlew :app:testDebugUnitTest --no-daemon --console=plain
./gradlew :app:lintDebug --no-daemon --console=plain
./gradlew :app:assembleDebug --no-daemon --console=plain
./gradlew :app:lintRelease :app:assembleRelease :app:minifyReleaseWithR8 --no-daemon --console=plain
```

On Windows PowerShell, set the required tools before running the same commands:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_HOME = 'C:\path\to\Android\Sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
.\gradlew :app:testDebugUnitTest --no-daemon --console=plain
```

Outputs:

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Unsigned release APK: `app/build/outputs/apk/release/app-release-unsigned.apk`

## Instrumentation

With a booted API 35+ emulator or connected device:

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.forgeandfable.data.local.AppDatabaseMigrationTest \
  --no-daemon --console=plain
```

The migration tests use the exported Room schemas in `app/schemas/` and cover v20→latest, v23→v24, v24→v25, v25→v26, and v26→v27. The CI workflow runs this class in a dedicated API 35 emulator job.

## CI and release

`.github/workflows/build.yml` keeps the normal checks together: debug unit tests, debug lint/build, release lint/build/R8, OSV dependency scanning, and Gitleaks history scanning. A separate `Room migration instrumentation` job runs the migration tests on an API 35 emulator with JDK 17. Gitleaks uses an explicit pinned image version.

Pushes to `main` also build and publish the current debug APK as a dated alpha GitHub Release. Pull requests run checks but do not publish releases. The published APK is a debug build for testing, not a production-signed release.

Release APKs are intentionally unsigned. No signing key or password belongs in this repository. Public distribution still requires a protected signing workflow with an externally managed key, verification, and a documented rotation/recovery process.

## Network and local development

Release builds disable cleartext traffic. Remote audiobook playback requires HTTPS; debug builds permit only loopback/emulator-host HTTP through the playback policy for local development. Local filesystem playback is independent of this network setting.
