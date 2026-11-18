# What CI can verify without a phone

Two lanes in this repository boot a real Android runtime on GitHub's emulator and
answer questions that unit tests cannot. This page says what each covers, what it
deliberately does not, and what genuinely still needs a physical device.

The existing `Build and Check` workflow (`build.yml`) is unchanged: its unit tests,
lint, R8 release build, Room migration instrumentation and secret scan stay the
merge gate. Both lanes below are separate workflows that run only when their own
inputs change, or by hand, so a normal pull request costs nothing extra.

## Baseline profile (`baseline-profile.yml`)

`app/src/main/baseline-prof.txt` is shipped in the APK's `assets/dexopt/baseline.prof`.
Before this lane existed, that file held the merged profiles of the app's dependencies
and **no** `com/forgeandfable` rules at all: Compose was AOT-compiled by its own
profile while the app's own startup path was compiled at first run by the JIT.

**Why an emulator is enough here.** A baseline profile records *which methods
executed* and how ART should flag them; it says nothing about how fast they ran.
Software rendering makes every frame timing in this lane meaningless and leaves the
executed-method set intact. This lane therefore produces a profile and no timings,
and no number from it may be quoted as a performance claim.

**What runs.** The `:baselineprofile` module (a `com.android.test` module, no app
code of its own) drives `:app`'s `benchmark` variant — the release build type signed
with the committed debug key, R8 and resource shrinking included — through
`BaselineProfileRule`: a cold start, then the Library tab, then two scrolls of the
grid. The profileable attribute those runs need lives only in
`app/src/benchmark/AndroidManifest.xml`, so no shipped build carries it.

**Where the profile goes.** Nowhere automatically. The collected rules are uploaded
as the `baseline-profile` artifact and summarised in the job output (total rules,
`com/forgeandfable` rules, app classes, top packages, and whether the committed file
still matches). Landing them is a separate, reviewed change that copies the artifact
over `app/src/main/baseline-prof.txt`. Silently committing to `main` from CI would
make the shipped profile something nobody read.

**Regenerate locally**, on a machine with a device or a KVM-capable emulator:

```bash
bash scripts/ci/generate-baseline-profile.sh          # writes app/build/baseline-profile/generated-baseline-prof.txt
bash scripts/ci/report-baseline-profile.py            # coverage numbers, no device needed
```

One caveat worth stating: because the `benchmark` variant is minified with the same
R8 rules as `release`, the collected descriptors are the obfuscated ones the shipped
APK carries. That is what makes the profile useful, and it also means a rule stops
resolving if a later R8 run renames that class. Unresolved rules are ignored rather
than fatal, and the drift report above is how you notice it is time to regenerate.

## Backup set (`backup-verification.yml`)

PR #155 could not prove on any available machine that `filesDir/library-snapshot/`
is actually inside the app's backup set, because that is a platform behaviour with no
JVM test. `scripts/ci/verify-backup-set.sh` proves it on the emulator:

1. install the debug APK, cold start once so the app creates its database, force-stop;
2. seed `files/library-snapshot/library-snapshot.json.gz` through `run-as` with known
   bytes and a recorded SHA-256;
3. select the local backup transport and run `bmgr backupnow com.forgeandfable.debug`;
4. read the payload the transport wrote (as root) and search it for the snapshot path
   and for the database file name;
5. uninstall, reinstall, `bmgr restore`, and compare the restored file's SHA-256.

The script reports which proof it reached. A restore with a matching checksum is the
strong claim. A payload that contains the snapshot path but no successful restore is
reported as **partial**, with the unproven part named, and never as a restore. The
database is expected to be *absent* from the payload; if it appears, the lane fails,
because that means `backup_rules.xml` or `data_extraction_rules.xml` stopped excluding
it. `BackupRulesTest` holds the same line statically, and this holds it on a runtime.

## What still needs a physical phone

Nothing in this section is inferable from an emulator, and no page in this repository
should claim otherwise.

**Performance, as a number.** FrameTiming jank, TTID and TTFD, the cost of one
`observeAllWithProgress()` emission against a real 1000-book database, reader
open-to-first-page for a real EPUB, and playback start latency. Software rendering
makes all of these meaningless; only a phone with a real GPU and a real network gives
numbers worth acting on.

**Play-installed behaviour.** Whether Play's delivery of the baseline profile
actually applies — `adb shell dumpsys package dexopt`, ART compilation state after a
Play install, cloud profiles. Installing an APK with `adb` is not installing from
Play, and the profile only earns its keep on the latter path.

**Audio output.** The playback stack binds real audio effects
(`LoudnessEnhancer`, `Equalizer`) to a real output device. Speaker, wired headset,
A2DP Bluetooth, volume behaviour, skip-silence against real gaps, and background
playback across process death and real media-session interactions all need hardware.
So does anything about battery or thermals during an hour of listening.

**Restore across devices.** The lane uses the local transport, because the Google
transport on an emulator has no account. Google cloud backup with its quota, and
device-to-device transfer over a cable, are different code paths in the platform and
are not exercised here. A phone-to-phone migration is the only real test of the
`data_extraction_rules.xml` side.

**Files and media the emulator does not have.** A real TorBox or Real-Debrid account
for provider resolve and re-download after restore; real EPUB/MOBI/PDF fixtures with
the WebView's first paint, images and fonts; low-RAM and low-storage conditions.
