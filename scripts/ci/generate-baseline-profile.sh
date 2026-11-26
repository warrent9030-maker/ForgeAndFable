#!/usr/bin/env bash
#
# Runs the baseline profile generator against an already-booted device and
# copies the collected rules to app/build/baseline-profile/generated-baseline-prof.txt.
#
# The result is a candidate, not a commit: a run that produced rules has to be
# reviewed and committed as app/src/main/baseline-prof.txt by hand, so that the
# diff a reviewer reads is the data the app will ship with. Never write it
# straight into the source tree from CI.
set -euo pipefail

cd "$(dirname "$0")/../.."

OUT_DIR="app/build/baseline-profile"
OUT_FILE="$OUT_DIR/generated-baseline-prof.txt"
mkdir -p "$OUT_DIR"

# EMULATOR: frame timings from swiftshader mean nothing and this run makes no
# timing claims. LOW-BATTERY and UNLOCKED are properties of a CI runner, not of
# the methods the app executes.
./gradlew :baselineprofile:connectedBenchmarkAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR,LOW-BATTERY,UNLOCKED \
  --no-daemon --console=plain

# Where the rule writes depends on the AGP task: the benchmark library hands the
# profile to the test runner's additional-output directory, which a connected
# task copies under the test module's build directory. If nothing landed there,
# pull it off the device instead of guessing further. Only the test module's
# build tree is searched, so a profile merged out of app/src can never be
# mistaken for a generated one.
GENERATED=$(find baselineprofile/build -name 'baseline-prof.txt' -print -quit 2>/dev/null || true)
if [ -z "$GENERATED" ]; then
  # The rule writes into a directory both the test app and the shell can read,
  # so the device copy survives the Gradle task and can be pulled directly.
  DEVICE_PATH=$(adb shell "find /sdcard /data/local/tmp /data/media -name 'baseline-prof.txt' 2>/dev/null" \
    | tr -d '\r' | head -1 || true)
  if [ -n "$DEVICE_PATH" ]; then
    adb pull "$DEVICE_PATH" "$OUT_FILE" >/dev/null
    GENERATED="$OUT_FILE"
  fi
fi

if [ -z "$GENERATED" ] || [ ! -f "$GENERATED" ]; then
  echo "No baseline-prof.txt was collected. What the test run did leave behind:" >&2
  find baselineprofile/build -type f 2>/dev/null | head -50 >&2
  adb shell "find /sdcard -name 'baseline-prof*'" 2>/dev/null | head -20 >&2
  exit 1
fi

[ "$GENERATED" = "$OUT_FILE" ] || cp "$GENERATED" "$OUT_FILE"

echo "Wrote $OUT_FILE from $GENERATED"
exec python3 scripts/ci/report-baseline-profile.py --require-app-rules
