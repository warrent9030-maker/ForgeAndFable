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

The migration tests use the exported Room schemas in `app/schemas/` and cover v20→latest, v23→v24, v24→v25, v25→v26, v26→v27, v27→v28, and v28→v29. The CI workflow runs this class in a dedicated API 35 emulator job.

## Release performance benchmarks and Baseline Profiles

The optional `:benchmark` module runs Macrobenchmark against the isolated
`performance` application variant (`com.forgeandfable.benchmark`). Its benchmark-only
activity seeds 500 synthetic books and a local 30-second WAV. Journeys cover cold/warm
startup, library scrolling, local playback, and controlled source fallback parsing.
The test APK uses `com.forgeandfable.macrobenchmark`. These fixtures do not modify
the normal debug application's library. The benchmark module is intentionally
not part of the normal debug or release build commands above.

With an API 33+ emulator or a physical device connected, build and run the
release-like benchmark smoke suite with:

```powershell
.\gradlew :benchmark:connectedBenchmarkPerformanceAndroidTest '-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark' --no-daemon --console=plain
```

Generate the profile from the same journeys with:

```powershell
.\gradlew :app:updateMeasuredBaselineProfile --no-daemon --console=plain
```

This generates `src/performance/generated/baselineProfiles/baseline-prof.txt`, filters
benchmark fixture classes, and copies measured rules into `app/src/main/baseline-prof.txt`
for ordinary release builds. Profile generation is never implicit in a normal build.
Review the generated rules before committing them. Emulator runs validate setup and journey wiring only; they do not
establish physical-device release speedups. For representative startup and
scroll latency, run the benchmark on a physical mid-range phone and compare
the default `CompilationMode.None` with `CompilationMode.Partial` by repeating the
benchmark command with `'-Pandroid.testInstrumentationRunnerArguments.forgeCompilation=profile'`.
Playback output is the elapsed time from clicking Play until the UI reports playing;
it includes UI Automator observation latency. The source fixture measures local
orchestration/parsing, not provider network latency. Keep those distinct from live checks.

## Android Auto

Forge & Fable is a media browse app. Android Auto renders Google’s media template from `PlaybackService`, not the phone Compose UI.

### Desktop Head Unit (car UI)

On a physical phone with a debug APK and at least one playable audiobook:

1. Install Android Auto from Play, sign in, and update it.
2. In Android Studio SDK Manager → SDK Tools, install **Android Auto Desktop Head Unit Emulator** (`extras;google;auto`).
3. Open Android Auto → tap the version until developer mode unlocks → enable **Unknown sources**.
4. Overflow menu → **Start head unit server**. Unlock the phone.
5. On the computer:

```bash
adb forward tcp:5277 tcp:5277
cd "$ANDROID_HOME/extras/google/auto"
chmod +x ./desktop-head-unit   # Linux/macOS once
./desktop-head-unit            # Windows: desktop-head-unit.exe
```

DHU 2.x can also use USB accessory mode: `./desktop-head-unit --usb`. Official steps: [Test using the Desktop Head Unit](https://developer.android.com/training/cars/testing/dhu).

In DHU, open media apps, select Forge & Fable, browse audiobooks, and play. Also force-stop the app on the phone and launch it only from DHU so `PlaybackService` starts with no activity on screen. Voice “play *title* from Forge & Fable” uses `MEDIA_PLAY_FROM_SEARCH` and matches audiobook title or author.

### Media Controller Test (no car UI)

Sideload Google’s [Media Controller Test](https://developer.android.com/media/optimize/mct) app and connect to Forge & Fable. Debug builds accept the Media3 (`androidx.media3.testapp.controller`) and legacy (`com.example.android.mediacontroller`) test packages. Release builds still reject them unless the controller is a trusted system app.

```bash
./gradlew :app:testDebugUnitTest --tests com.forgeandfable.domain.player.CarMediaControllerPolicyTest --tests com.forgeandfable.domain.player.CarAutomotiveManifestTest --tests com.forgeandfable.domain.player.CarMediaRequestControllerTest --tests com.forgeandfable.domain.player.CarVoiceSearchPolicyTest --no-daemon --console=plain
```

## CI and release

`.github/workflows/build.yml` keeps the normal checks together: debug unit tests, debug lint/build, release lint/build/R8, **release AAB**, OSV dependency scanning, and Gitleaks history scanning. A separate `Room migration instrumentation` job runs the migration tests on an API 35 emulator with JDK 17. Gitleaks uses an explicit pinned image version.

Pushes to `main` also build and publish the current debug APK as a dated alpha GitHub Release. Pull requests run checks but do not publish releases. The published APK is a debug build for testing, not a production-signed release.

CI does not hold the Play upload key. Release artifacts in CI are unsigned unless `FORGE_RELEASE_*` secrets are injected. No signing key or password belongs in this repository.

## Network and local development

Release builds disable cleartext traffic. Remote audiobook playback requires HTTPS; debug builds permit only loopback/emulator-host HTTP through the playback policy for local development. Local filesystem playback is independent of this network setting.
