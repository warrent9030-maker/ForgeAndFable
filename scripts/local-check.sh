#!/usr/bin/env bash
set -euo pipefail

usage() {
  echo "Usage: $0 [--skip-emulator-if-unavailable]"
  echo "Requires JDK 17, Android SDK Platform 37.0, and a booted API 35+ device/emulator."
}

skip_emulator=false
for arg in "$@"; do
  case "$arg" in
    --skip-emulator-if-unavailable) skip_emulator=true ;;
    --help|-h) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
  esac
done

cd "$(dirname "${BASH_SOURCE[0]}")/.."
command -v adb >/dev/null || { echo "ERROR: adb is required to check attached devices." >&2; exit 1; }
devices=$(adb devices)
attached=$(printf '%s\n' "$devices" | awk 'NR > 1 && NF >= 2 { count++ } END { print count+0 }')
ready=$(printf '%s\n' "$devices" | awk 'NR > 1 && $2 == "device" { count++ } END { print count+0 }')
run_migrations=true
if (( attached == 0 )); then
  if "$skip_emulator"; then
    echo "WARNING: SKIPPING instrumentation: no device attached. This is NOT a full merge-gate pass." >&2
    run_migrations=false
  else
    echo "ERROR: No device attached. Boot an API 35+ emulator, or explicitly use --skip-emulator-if-unavailable for a partial check." >&2
    exit 1
  fi
elif (( ready != attached )); then
  echo "ERROR: Attached device is offline or unauthorized; skipping is not allowed." >&2
  exit 1
fi

echo "== Whitespace =="
git diff --check
echo "== Unit tests, lint, debug build =="
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon --console=plain
echo "== Unsigned release lint, APK, AAB, R8 =="
./gradlew :app:lintRelease :app:assembleRelease :app:bundleRelease :app:minifyReleaseWithR8 \
  -PversionCode=5 -PversionName=1.0.0 -PallowUnsigned=true --no-daemon --console=plain

if "$run_migrations"; then
  echo "== Room migration, car artwork and reader-flow instrumentation =="
  ./gradlew :app:connectedDebugAndroidTest \
    "-Pandroid.testInstrumentationRunnerArguments.class=com.forgeandfable.data.local.AppDatabaseMigrationTest,com.forgeandfable.domain.player.CarMediaBrowseInstrumentedTest#browseItemPreservesArtworkWithoutPlaybackUri,com.forgeandfable.ui.screens.reader.ReaderFlowsInstrumentedTest" \
    --no-daemon --console=plain
fi

if command -v osv-scanner >/dev/null; then
  echo "== OSV release dependencies =="
  ./gradlew -I gradle/osv-runtime.init.gradle :app:exportReleaseRuntimeSbom \
    --no-daemon --no-configuration-cache --console=plain
  osv-scanner scan source --no-ignore app/build/reports/osv/release.cdx.json
else
  echo "NOTICE: osv-scanner not installed; skipping OSV dependency scan."
fi
if command -v gitleaks >/dev/null; then
  if [[ $(git rev-parse --is-shallow-repository) == true ]]; then
    echo "ERROR: Gitleaks history scan requires a full clone; run git fetch --unshallow." >&2
    exit 1
  fi
  gitleaks detect --source=. --no-banner --redact
else
  echo "NOTICE: gitleaks not installed; skipping secret history scan."
fi

if "$run_migrations"; then
  echo "Local merge gate PASSED (see notices for optional scans)."
else
  echo "PARTIAL checks passed; instrumentation still required before merge."
fi
