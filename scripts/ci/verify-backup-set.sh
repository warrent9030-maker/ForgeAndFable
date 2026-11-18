#!/usr/bin/env bash
#
# Proves, on a running Android device or emulator, what PR #155 could not:
# that filesDir/library-snapshot/ is inside the app's backup set and survives a
# restore, and that the Room database is not.
#
# Runs on the debug variant because seeding the snapshot needs `run-as`, and
# `adb root` because reading the transport's payload needs it (google_apis
# images allow both; google_apis_playstore images allow neither).
#
# The claim it makes is only as strong as what it printed: this script reports
# which of two proofs it reached (a real restore, or the payload's contents) and
# fails if it reached neither. It never calls a payload match a restore.
set -uo pipefail

PKG="${PKG:-com.forgeandfable.debug}"
APK="${APK:-app/build/outputs/apk/debug/app-debug.apk}"
SNAPSHOT_REL="files/library-snapshot/library-snapshot.json.gz"
RESTORE_WAIT_SECONDS="${RESTORE_WAIT_SECONDS:-60}"

SUCCESSES=()
PROBLEMS=()
proven_restore=false
proven_payload=false
payload_has_snapshot=false
payload_has_database=false
database_present_on_device=false

log() { printf '\n=== %s ===\n' "$*"; }
pass() { SUCCESSES+=("$1"); echo "PASS: $1"; }
fail() { PROBLEMS+=("$1"); echo "FAIL: $1" >&2; }

summary_and_exit() {
  log "Summary"
  echo "Restore and checksum match:    $proven_restore"
  echo "Snapshot path in payload:      $payload_has_snapshot"
  echo "Database path in payload:      $payload_has_database (expected false)"
  echo "Database existed on device:    $database_present_on_device"
  for line in "${SUCCESSES[@]:-}"; do [ -n "$line" ] && echo "PASS: $line"; done
  for line in "${PROBLEMS[@]:-}"; do [ -n "$line" ] && echo "FAIL: $line"; done

  if [ ${#PROBLEMS[@]} -gt 0 ]; then
    exit 1
  fi
  if [ "$proven_restore" = false ] && [ "$proven_payload" = false ]; then
    echo "Neither the restore nor the payload inspection showed the snapshot file." >&2
    exit 1
  fi
  if [ "$payload_has_database" = true ]; then
    echo "The database is in the backup payload; backup_rules.xml/data_extraction_rules.xml no longer exclude it." >&2
    exit 1
  fi
  echo
  if [ "$proven_restore" = true ]; then
    echo "PROVEN: the snapshot file round-tripped through backup and restore; the database did not."
  else
    echo "PARTIAL: the snapshot path is in the transport payload, but the restore itself did not run."
    echo "Exactly what remains unproven: that the platform hands the file back on restore."
  fi
}

wait_for_boot() {
  adb wait-for-device
  for _ in $(seq 1 60); do
    if [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
      return 0
    fi
    sleep 2
  done
  fail "sys.boot_completed never became 1"
}

sha_of_device_file() {
  adb exec-out run-as "$PKG" cat "$SNAPSHOT_REL" 2>/dev/null | sha256sum | awk '{print $1}'
}

log "Booting and unlocking"
wait_for_boot
# The local transport refuses a backup while the user is locked, and a headless
# emulator boots straight to the keyguard.
adb shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb shell wm dismiss-keyguard >/dev/null 2>&1
sleep 1

log "Rooting adbd so the transport's payload can be read"
adb root >/dev/null 2>&1
adb wait-for-device
sleep 2
ADBD_UID="$(adb shell id -u | tr -d '\r')"
echo "adbd uid: $ADBD_UID"
if [ "$ADBD_UID" != "0" ]; then
  fail "adbd is not root, so the backup payload cannot be inspected (a google_apis image is required)"
fi

log "Selecting a backup transport"
adb shell bmgr enable true
# The Google transport on an emulator has no account, so the local one is what
# can actually hold a backup. Either of its two names is accepted.
LOCAL_TRANSPORT="$(adb shell bmgr list transports | tr -d '\r' | grep -F 'LocalTransport' | head -1 | sed -E 's/^[*[:space:]]+//' || true)"
if [ -z "$LOCAL_TRANSPORT" ]; then
  fail "no local backup transport is present; nothing else on an emulator can hold a backup"
  LOCAL_TRANSPORT="com.android.localtransport/.LocalTransport"
fi
echo "Local transport: $LOCAL_TRANSPORT"
adb shell bmgr transport "$LOCAL_TRANSPORT"

log "Installing $APK"
if ! adb install -r "$APK" >/dev/null; then
  fail "could not install $APK (build it with :app:assembleDebug first)"
  summary_and_exit
fi

log "One cold start, so the app creates its database and its directories"
adb shell am start -W -n "$PKG/com.forgeandfable.MainActivity" >/dev/null 2>&1
sleep 8
adb shell am force-stop "$PKG"
sleep 1

if adb shell run-as "$PKG" ls databases 2>/dev/null | tr -d '\r' | grep -q '\.db'; then
  database_present_on_device=true
fi

log "Seeding $SNAPSHOT_REL with a file whose bytes are known"
PROBE_DIR="$(mktemp -d)"
PROBE="$PROBE_DIR/library-snapshot.json.gz"
printf '{"probe":"forge-and-fable backup set","at":"%s"}\n' "$(date -u +%FT%TZ)" | gzip -9 > "$PROBE"
EXPECTED_SHA="$(sha256sum "$PROBE" | awk '{print $1}')"
echo "Expected sha256: $EXPECTED_SHA"
adb push "$PROBE" /data/local/tmp/forge-snapshot-probe.gz >/dev/null
adb shell run-as "$PKG" mkdir -p files/library-snapshot
adb shell run-as "$PKG" cp /data/local/tmp/forge-snapshot-probe.gz "$SNAPSHOT_REL"
SEEDED_SHA="$(sha_of_device_file)"
if [ "$SEEDED_SHA" = "$EXPECTED_SHA" ]; then
  pass "the probe is in place in filesDir before the backup"
else
  fail "the probe never reached filesDir (sha $SEEDED_SHA)"
  summary_and_exit
fi

log "bmgr backupnow $PKG"
BACKUP_OUT="$(adb shell bmgr backupnow "$PKG" 2>&1 | tr -d '\r')"
echo "$BACKUP_OUT"
if grep -q 'Success' <<<"$BACKUP_OUT"; then
  pass "bmgr backupnow reported Success for $PKG"
else
  fail "bmgr backupnow did not report Success, so there is no payload to inspect"
fi

log "Backup state as the platform reports it"
adb shell dumpsys backup 2>/dev/null | sed -n '1,60p'

log "Inspecting the transport payload for the snapshot path"
PAYLOAD_REPORT="$(python3 - "$PKG" <<'PY'
import os, sys, zlib, gzip

targets = [b"library-snapshot", b"forge_and_fable", b".db"]
files = []
for root in ("/data/backup", "/data/data/com.android.localtransport", "/data/misc/backup"):
    for dirpath, _dirnames, filenames in os.walk(root):
        for name in filenames:
            path = os.path.join(dirpath, name)
            try:
                if os.path.getsize(path) > 200 * 1024 * 1024:
                    continue
            except OSError:
                continue
            files.append(path)

def variants(blob):
    yield blob
    for wbits in (15, 31, -15):
        try:
            if wbits == 31:
                yield gzip.decompress(blob)
            else:
                d = zlib.decompressobj(wbits)
                yield d.decompress(blob)
        except Exception:
            continue

for path in files:
    try:
        with open(path, "rb") as handle:
            blob = handle.read()
    except OSError:
        continue
    for data in variants(blob):
        snapshot = b"library-snapshot" in data
        database = b"forge_and_fable.db" in data
        if snapshot or database:
            print(f"{path}\tsnapshot={snapshot}\tdatabase={database}")
            break
PY
)"

echo "${PAYLOAD_REPORT:-<no payload file mentioned either path>}"
if grep -q 'snapshot=True' <<<"$PAYLOAD_REPORT"; then
  payload_has_snapshot=true
  proven_payload=true
  pass "the snapshot path is in the transport payload"
fi
if grep -q 'database=True' <<<"$PAYLOAD_REPORT"; then
  payload_has_database=true
fi

log "Restoring: uninstall, reinstall, bmgr restore"
TOKEN="$(adb shell bmgr list sets | tr -d '\r' | awk 'NR==1 && NF {print $1}')"
echo "Backup set token: ${TOKEN:-<none>}"
adb shell run-as "$PKG" ls -l "$SNAPSHOT_REL" >/dev/null 2>&1 && echo "(the probe was present before the uninstall)"
adb uninstall "$PKG" >/dev/null
if adb shell "ls /data/data/$PKG" >/dev/null 2>&1; then
  echo "data directory survived the uninstall, which it should not"
fi
adb install -r "$APK" >/dev/null 2>&1 || fail "could not reinstall $APK"
# Leave the app stopped: a restore into a running app is refused, and starting
# it first would let AutoBackupUseCase write over what is being restored.
if [ -n "$TOKEN" ]; then
  RESTORE_OUT="$(adb shell bmgr restore -f "$TOKEN" "$PKG" 2>&1 | tr -d '\r')"
  echo "$RESTORE_OUT"
else
  fail "there was no backup set token to restore from"
fi

log "Looking for the restored file"
RESTORED=false
for _ in $(seq 1 "$RESTORE_WAIT_SECONDS"); do
  ACTUAL_SHA="$(sha_of_device_file)"
  if [ -n "$ACTUAL_SHA" ] && [ "$ACTUAL_SHA" != "$(printf '' | sha256sum | awk '{print $1}')" ]; then
    echo "Restored sha256: $ACTUAL_SHA"
    if [ "$ACTUAL_SHA" = "$EXPECTED_SHA" ]; then
      proven_restore=true
      pass "the snapshot file came back from the backup with identical bytes"
    else
      fail "a file came back but its bytes differ from the probe"
    fi
    RESTORED=true
    break
  fi
  sleep 1
done
if [ "$RESTORED" = false ]; then
  echo "No files/library-snapshot/library-snapshot.json.gz came back within ${RESTORE_WAIT_SECONDS}s."
  echo "That alone is not a failure: whether this platform build's bmgr can restore"
  echo "into a reinstalled package varies by API level and transport. The payload"
  echo "inspection above is the fallback evidence."
fi

summary_and_exit
