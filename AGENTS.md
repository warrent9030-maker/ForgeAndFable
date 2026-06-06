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
