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
./gradlew :app:lintRelease :app:assembleRelease :app:bundleRelease :app:minifyReleaseWithR8 --no-daemon --console=plain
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
- Unsigned release APK (no upload key configured): `app/build/outputs/apk/release/app-release-unsigned.apk`
- Unsigned release AAB (no upload key configured): `app/build/outputs/bundle/release/app-release.aab`
- Signed release AAB (upload key configured): `app/build/outputs/bundle/release/app-release.aab`

Google Play closed testing requires the AAB, not the APK. Pass a monotonic `-PversionCode=N` for every Play upload; the local default is `1`.

## Play upload signing

Do **not** use `app/keystores/forgeandfable-debug.jks` as the Play upload key. Generate a new upload keystore offline, keep it out of git, and enrol Play App Signing on the first Console upload.

Copy `keystore.properties.example` to `keystore.properties` (gitignored) or export the same values:

```bash
export FORGE_RELEASE_STORE_FILE=/absolute/path/to/forge-and-fable-upload.jks
export FORGE_RELEASE_STORE_PASSWORD='…'
export FORGE_RELEASE_KEY_ALIAS=upload
export FORGE_RELEASE_KEY_PASSWORD='…'

./gradlew :app:bundleRelease -PversionCode=2 --no-daemon --console=plain
```

Without those values, `bundleRelease` still succeeds and produces an **unsigned** AAB so CI can verify R8. Play will reject an unsigned AAB.

Keep the mapping file from `app/build/outputs/mapping/release/` for any tester crash that needs deobfuscation.

## Instrumentation

With a booted API 35+ emulator or connected device:

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.forgeandfable.data.local.AppDatabaseMigrationTest \
  --no-daemon --console=plain
```

The migration tests use the exported Room schemas in `app/schemas/` and cover v20→latest, v23→v24, v24→v25, v25→v26, v26→v27, and v27→v28. The CI workflow runs this class in a dedicated API 35 emulator job.

## CI and release

`.github/workflows/build.yml` keeps the normal checks together: debug unit tests, debug lint/build, release lint/build/R8, **release AAB**, OSV dependency scanning, and Gitleaks history scanning. A separate `Room migration instrumentation` job runs the migration tests on an API 35 emulator with JDK 17. Gitleaks uses an explicit pinned image version.

Pushes to `main` also build and publish the current debug APK as a dated alpha GitHub Release. Pull requests run checks but do not publish releases. The published APK is a debug build for testing, not a production-signed release.

CI does not hold the Play upload key. Release artifacts in CI are unsigned unless `FORGE_RELEASE_*` secrets are injected. No signing key or password belongs in this repository.

## Network and local development

Release builds disable cleartext traffic. Remote audiobook playback requires HTTPS; debug builds permit only loopback/emulator-host HTTP through the playback policy for local development. Local filesystem playback is independent of this network setting.
