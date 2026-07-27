# Building Forge & Fable

## Prerequisites

- **JDK 17** or later — [Download](https://adoptium.net/temurin/releases/?version=17)
- **Android Studio** Hedgehog (2023.1.1) or later — [Download](https://developer.android.com/studio)
- **Android SDK** — API 36 (installed via Android Studio SDK Manager)
- **Git**

## Quick Start (Terminal)

```bash
# 1. Navigate to the project
cd ForgeAndFable

# 2. Download the Gradle wrapper jar
gradle wrapper --gradle-version=8.7
# If gradle is not installed: download from
# https://services.gradle.org/distributions/gradle-8.7-bin.zip
# and place gradle-wrapper.jar in gradle/wrapper/

# 3. Build debug APK
./gradlew assembleDebug

# APK location:
#   app/build/outputs/apk/debug/app-debug.apk
```

## Quick Start (Android Studio)

1. **Open project**: File → Open → select the `ForgeAndFable/` directory
2. **Sync**: Wait for Gradle sync to finish (downloads dependencies)
3. **Run**: Select `app` configuration → Run ▶️ (or Build → Build Bundle(s) / APK(s) → Build APK)

## Build Variants

| Variant | Command | APK Location |
|---------|---------|--------------|
| Debug   | `./gradlew assembleDebug` | `app/build/outputs/apk/debug/app-debug.apk` |
| Release | `./gradlew assembleRelease` | `app/build/outputs/apk/release/app-release-unsigned.apk` |

The debug APK is ready to install on any device or emulator.

## Installing on Device

```bash
# With USB debugging enabled:
adb install app/build/outputs/apk/debug/app-debug.apk

# Or drag the APK onto an emulator, or
# open the APK from Android Studio's "Device Explorer"
```

## CI Build (GitHub Actions)

Push to `main` or `dev` triggers an automatic build via the workflow in
`.github/workflows/build.yml`. The debug APK is uploaded as a build
artifact and is available under the Actions tab for 7 days.

### Release signing

Release APKs are intentionally assembled unsigned. No production private key
or password is stored in this repository. A distribution workflow must inject
a new, uncompromised signing key from a protected secret store and sign the
artifact after the build. Never add a fallback signing password to Gradle.

When production signing is introduced, generate the key outside the repository,
store it only in the distribution service's protected secret store, and document
the rotation/recovery procedure without recording credentials.

## Dependencies

The project uses a version catalog approach — all dependency versions
are declared in `app/build.gradle.kts`. Key libraries:

| Library | Version | Purpose |
|---------|---------|---------|
| Compose BOM | 2025.09.00 | UI framework |
| Room | 2.6.1 | Local database |
| Hilt | 2.52 | Dependency injection |
| Retrofit | 2.11.0 | TorBox API client |
| OkHttp | 4.12.0 | HTTP + auth interceptor |
| Coil | 2.6.0 | Image loading |
| Media3 (ExoPlayer) | 1.3.1 | Audiobook playback |
| WorkManager | 2.10.0 | Background scraper sync and durable download recovery |
| Security Crypto | 1.1.0 | Encrypted token storage |
| Kotlinx Serialization | 1.6.3 | JSON parsing |
