# Closed-test release checklist

Updated 7 September 2026 from the live Play Console and local verification. This supersedes the August checklist and the operator-status assumptions in `CLOSED_TEST_RELEASE_PLAN.md`.

**Current status: WITHDRAWN FROM REVIEW — waiting for reviewer API access.** The initial v6 submission on 7 September was withdrawn at the owner's request to correct reviewer access. Console confirmed all 15 changes are retained under “Changes not yet submitted for review.” The sign-in form is prepared but unsaved, awaiting a working test TorBox API key and the owner's full-access confirmation. Do not resubmit before completing that entry. See [reviewer access handoff](PLAY_REVIEW_ACCESS.md).

## Release and Console setup

- [x] Closed testing — Alpha contains versionCode **6**, versionName `0.1.0-alpha`, uploaded 6 September 2026.
- [x] Release bundle is signed; upload-signing configuration already exists locally. Do not generate a replacement upload key.
- [x] Play's bundle explorer reports target SDK **36**, minimum API **26**, and **16 KB page-size support**.
- [x] R8 mapping is attached to the Play artifact.
- [x] Existing local v6 AAB, upload-signed APK, mapping and SHA-256 hashes archived under `app/release/play-v6-2026-09-07/` (gitignored).
- [x] Archived mapping hash matches the mapping embedded in the archived AAB.
- [x] Store listing, support contact, content rating, audience, ads, Data safety and other required declarations are configured.
- [ ] Correct sign-in details from unrestricted access: a prepared entry contains the existing Alice demo source URL and provider instructions. Add a test TorBox API key in the Password field, verify access, confirm full access, then Add and Save. This form remains unsaved until then.
- [x] Foreground-service declarations have saved Drive video links: download demonstration for v6 and background playback demonstration for v5. Both are shared with anyone holding the link; Chrome playback was verified. No new video is required merely because the old checklist says one is missing.
- [x] [Public privacy policy](https://warrent9030-maker.github.io/forgeandfable-privacy/) opens without authentication. The private application repository's Pages setup is irrelevant to this live URL.
- [x] Alpha targets 177 countries/regions and uses `forge-and-fable-beta-testers@googlegroups.com` for tester eligibility.
- [x] Tester opt-in link is [Google Play testing](https://play.google.com/apps/testing/com.forgeandfable).
- [ ] Resubmit all pending changes only after reviewer access is complete. The earlier submission was withdrawn; the v6 bundle and listing changes are retained.
- [ ] Google approves the release and makes it available to eligible testers.

Managed publishing is off. Approved changes are configured to publish automatically; this is a closed-test rollout, not a production launch. Next upload must use an unused version code greater than 6; recheck Console first.

## Verification on 7 September

- [x] Existing emulator instrumentation: seven Room migration tests and five backup-import tests passed (12 total).
- [x] Installed release package `com.forgeandfable` identifies as v6 / target 36 and cold-launched successfully after force-stop.
- [x] Fresh full JVM suite: **1,024 tests passed**, zero failures/errors/skips. Debug and release lint each passed with **zero errors and seven existing warnings**. Combined Gradle command completed successfully in 8m 5s; unchanged report outputs could be reused by Gradle.
- [ ] Physical-phone checks on the Play-delivered build: local import without credentials, playback/seek/resume, lock-screen/Bluetooth controls, offline playback, reader, interrupted downloads and backup/restore.
- [ ] Review Google's pre-launch report when available. At this check the report overview had no generated report; this is not a clean report result.

The current working tree contains the September implementation changes and is not clean. The existing v6 artifacts were preserved without rebuilding or renumbering them. The archive is the local release output; a byte-for-byte comparison against a fresh Console download was unavailable because Chrome blocked the download.

## Tester recruitment and production access

- [x] [Tester group](https://groups.google.com/g/forge-and-fable-beta-testers) exists and allows anyone on the web to join.
- [ ] Recruit testers: the group had **one member** when checked on 7 September.
- [ ] Once the release is available, have testers join the group, opt in on Play with the same account, install, use the app and provide feedback.
- [ ] For the applicable newer-personal-account production gate, maintain at least **12 Play-opted-in testers for 14 continuous days** before applying for production access. Group membership alone does not meet this requirement.

Ready-to-share instructions: [Tester guide](CLOSED_TEST_TESTER_GUIDE.md). No invitations or messages were sent by the agent.

## Does not block the free closed test

Play Billing/trial/lifetime purchase implementation, a marketing website, further physical-device performance tuning, and broader provider/device coverage can follow during testing. Do not add analytics, telemetry, an app account service, or a backend for this release.
