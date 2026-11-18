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
./gradlew :app:lintRelease :app:assembleRelease :app:bundleRelease :app:minifyReleaseWithR8 \
  -PversionCode=5 -PversionName=1.0.0 -PallowUnsigned=true --no-daemon --console=plain
```

That last line is the check that release still compiles: it builds on purpose without the upload key. A real Play upload uses the same tasks without `-PallowUnsigned=true`, as described under "Play upload signing".

On Windows PowerShell, set the required tools before running the same commands:

```powershell
$env:JAVA_HOME = 'C:\path\to\jdk-17'
$env:ANDROID_HOME = 'C:\path\to\Android\Sdk'
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
.\gradlew :app:testDebugUnitTest --no-daemon --console=plain
```

Outputs:

- Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
- Release AAB for Play: `app/build/outputs/bundle/release/app-release.aab`
- Release APK: `app/build/outputs/apk/release/app-release.apk`

Google Play needs the AAB, not the APK.

## Release version and signing guards

`versionCode` and `versionName` have one source of truth: the `-PversionCode` and `-PversionName` properties. A release build has no default for either, so `:app:assembleRelease` and `:app:bundleRelease` stop at `validateReleaseInputs` before compiling anything:

```
Release builds need an explicit version and nothing was built.
  ./gradlew :app:bundleRelease -PversionCode=<n> -PversionName=<x.y.z>
  e.g. ./gradlew :app:bundleRelease -PversionCode=5 -PversionName=1.0.0
versionCode must be above the last one uploaded to Play, which is
recorded in release/shipped-version-code.txt. See BUILD.md, "Play upload signing".
```

`release/shipped-version-code.txt` records the highest versionCode uploaded to Play (4, from closed testing). A release build at or below it fails, because Play refuses a code it already has. Set that file to the code you actually uploaded after each upload.

The same guard refuses a release build with no upload key, so `:app:bundleRelease` cannot quietly produce an unsigned bundle:

```
Refusing to build an unsigned Play upload artifact.
  Missing: FORGE_RELEASE_STORE_FILE, FORGE_RELEASE_STORE_PASSWORD, ...
```

After `:app:bundleRelease`, `verifyReleaseBundle` opens the built AAB, requires its `META-INF` signature block and prints the version it carries. CI and local R8 checks build unsigned on purpose with `-PallowUnsigned=true` plus explicit version numbers; an upload never uses that flag. Debug builds keep a local fallback version and are unaffected.

## Play upload signing

Nothing about the upload key is in this repository. What remains is four values and one keystore on the machine that uploads:

1. Keep the upload keystore outside the repository, for example `~/.android-keys/forge-and-fable-upload.jks`. Create it once if it does not exist:

```bash
mkdir -p ~/.android-keys
keytool -genkeypair -keystore ~/.android-keys/forge-and-fable-upload.jks \
  -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

2. Put the four values in `keystore.properties` at the repository root (gitignored; see `keystore.properties.example`) or export them:

```bash
export FORGE_RELEASE_STORE_FILE=$HOME/.android-keys/forge-and-fable-upload.jks
export FORGE_RELEASE_STORE_PASSWORD='…'
export FORGE_RELEASE_KEY_ALIAS=upload
export FORGE_RELEASE_KEY_PASSWORD='…'
```

3. Build and check the upload:

```bash
./gradlew :app:bundleRelease -PversionCode=5 -PversionName=1.0.0 --no-daemon --console=plain
```

Do **not** use `app/keystores/forgeandfable-debug.jks` as the Play upload key. Enrol Play App Signing on the first Console upload, keep the mapping file from `app/build/outputs/mapping/release/` for any tester crash that needs deobfuscation, and raise `release/shipped-version-code.txt` to 5 afterwards.

## Commercial model

Forge & Fable 1.0 is a paid app, and the price is set in Play Console on the app's pricing page, not in the build. The repository has no billing library, no in-app purchase and no entitlement code, so the only thing to get right is the price itself: Play does not let a free app become paid later without republishing, so the paid price must be set before the production release is submitted, not after it.


## Instrumentation

With a booted API 35+ emulator or connected device:

```bash
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.forgeandfable.data.local.AppDatabaseMigrationTest \
  --no-daemon --console=plain
```

The migration tests use the exported Room schemas in `app/schemas/` and cover v20→latest, v23→v24, v24→v25, v25→v26, v26→v27, and v27→v28. The CI workflow runs this class in a dedicated API 35 emulator job.

### Baseline profile and backup verification

Two more emulator lanes produce evidence that unit tests cannot. Both are separate
workflows that run only when their own inputs change, or on **Run workflow**, so they
never hold up a normal pull request. `docs/CI_VERIFICATION.md` says exactly what each
one proves and what still needs a physical phone.

The app's own baseline profile is generated by running the `:baselineprofile` module
against the release-shaped `benchmark` variant:

```bash
bash scripts/ci/generate-baseline-profile.sh   # writes app/build/baseline-profile/generated-baseline-prof.txt
bash scripts/ci/report-baseline-profile.py     # rule counts, no device needed
```

The result is never committed by CI. Landing it means copying that artifact over
`app/src/main/baseline-prof.txt` in a reviewed change of its own, since the file is
source that ships inside the APK.

The backup set claim is checked on the same emulator by
`scripts/ci/verify-backup-set.sh`, which seeds `filesDir/library-snapshot/`, runs
`bmgr backupnow`, inspects the transport payload, then uninstalls, reinstalls and
restores. It prints whether it reached a real restore or only the payload, and fails
if it reached neither.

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

CI does not hold the Play upload key. Its release job passes `-PallowUnsigned=true` and explicit version numbers, so the bundle it builds is unsigned and never uploaded, and `verifyReleaseBundle` reports that. No signing key or password belongs in this repository.

## Network and local development

Release builds disable cleartext traffic. Remote audiobook playback requires HTTPS; debug builds permit only loopback/emulator-host HTTP through the playback policy for local development. Local filesystem playback is independent of this network setting.
