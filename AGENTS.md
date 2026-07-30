# Build Guide

## Environment Requirements

- **JDK 17** is required. JDK 21 is installed but only has JRE (missing `jlink`), so builds must use JDK 17:
  ```
  JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew <task>
  ```

## Version Code

- GitHub Actions CI uses `github.run_number` as `versionCode` via `-PversionCode=<number>`
- Check latest release run number before building locally:
  ```
  gh release list --repo warrent9030-maker/ForgeAndFable --limit 5
  ```
- Version codes are in the release tag format: `v0.1.0-alpha.YYYYMMDD.<run_number>`
- Always build with a version code **higher** than the latest release so the APK can update existing installs:
  ```
  JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug -PversionCode=<next_number>
  ```

## Signing

- **Debug keystore**: `app/keystores/forgeandfable-debug.jks` (committed to repo)
  - Password: `forgeandfable`
  - Key alias: `forgeandfable-debug`
- **No release keystore** exists. All GitHub releases ship debug APKs.
- Debug builds have `applicationIdSuffix = ".debug"` → application ID is `com.forgeandfable.debug`

## Building APKs

**Debug APK** (signed, installable):
```
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug -PversionCode=<number>
```
Output: `app/build/outputs/apk/debug/app-debug.apk`

**Release APK** (unsigned, needs manual signing):
```
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleRelease -PversionCode=<number>
```
Output: `app/build/outputs/apk/release/app-release-unsigned.apk`

Sign with:
```
~/Android/Sdk/build-tools/34.0.0/apksigner sign \
  --ks app/keystores/forgeandfable-debug.jks \
  --ks-pass pass:forgeandfable \
  --key-pass pass:forgeandfable \
  --ks-key-alias forgeandfable-debug \
  --out app/build/outputs/apk/release/app-release-signed.apk \
  app/build/outputs/apk/release/app-release-unsigned.apk
```

## Installing on Device

```
~/Android/Sdk/platform-tools/adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If adb is not connected, transfer the APK to the phone and install manually. If "app not installed" error occurs, it's likely a version code or signing mismatch — uninstall the existing app first.

## CI/CD

- `.github/workflows/build.yml` runs on push to `main` and `dev`
- Builds debug + release APKs, runs lint/check/tests, OSV dependency scan
- On `main` pushes: creates GitHub Release with the debug APK

## Cursor Cloud specific instructions

The cloud VM snapshot already provides the full toolchain, so the update script only refreshes Gradle dependencies:

- **JDK 17** at `/usr/lib/jvm/java-17-openjdk-amd64` (JDK 21 is also present but lacks `jlink`; always build with 17).
- **Android SDK** at `~/Android/Sdk` (`ANDROID_HOME`/`ANDROID_SDK_ROOT` are exported in `~/.bashrc`, and `sdk.dir` is written to the gitignored `local.properties`). Installed packages: `platform-tools`, `platforms;android-36`, `build-tools;36.0.0`, `emulator`, and `system-images;android-34;google_apis;x86_64`.
- Standard build/test/lint/run commands are in the sections above and in `README.md` — do not duplicate them.

### Running the app on the emulator (important caveats)

The cloud VM has **no KVM** (`/dev/kvm` absent), so only a software-rendered emulator works. It is slow but functional:

```
emulator -avd ff_test -no-accel -gpu swiftshader_indirect -no-audio -no-boot-anim -no-snapshot -no-window -memory 4096 -cores 4
```

- An AVD named `ff_test` (Pixel 5, `android-34 google_apis x86_64`) is preconfigured with 4096M RAM / 512M heap. Boot takes ~2–3 min; poll `adb shell getprop sys.boot_completed`.
- Because the CPU is un-accelerated, **background system apps (SystemUI, Pixel Launcher, Digital Wellbeing) frequently pop "isn't responding" ANR dialogs** — these are emulator artifacts, NOT Forge & Fable bugs. Mitigate with `adb shell settings put global anr_show_background 0` and by disabling animations (`window_animation_scale`/`transition_animation_scale`/`animator_duration_scale` = 0). The app itself runs normally underneath.
- Installing the APK: disable package verification first (`adb shell settings put global package_verifier_enable 0`) or `adb install` fails with `INSTALL_FAILED_VERIFICATION_FAILURE` (integrity check times out on the slow emulator). Install with `adb install -r -g -t <apk>`.
- Skip the first-run notification dialog with `adb shell pm grant com.forgeandfable.debug android.permission.POST_NOTIFICATIONS`.
- The emulator runs headless (`-no-window`), so `RecordScreen` cannot capture it. Use `adb exec-out screencap -p > out.png` for screenshots and `adb shell screenrecord` for video.

### App behavior notes

- The **Discover** screen loads live catalog data (Popular Audiobooks, New Arrivals, genres, cover art) from public APIs (Audnex/Audible, Open Library, Google Books) — no token required, just device network.
- Debrid **downloads** require a TorBox or Real-Debrid token entered in Settings; only one provider can be active at a time.
