# Download and streaming visibility plan

Reviewed 5 September 2026 against commit `f1ad02b`.

Users should always be able to tell what is happening, why they are waiting, whether the app will continue automatically, and what action they can take. This plan follows a static review of the worker, downloader, playback coordinator/manager, provider preparation, Home/detail/player UI, notifications, and relevant tests. No device reproduction or test run was performed; application code is unchanged.

## Implementation update

Implemented locally after this review:

- Explicit player buffering, audio-focus wait, reconnecting, and failure states; failed recovery exposes Retry and a route to other sources. Recovery preserves pause intent and rejects results from superseded sessions.
- A shared, tested attempt runner for both individual and batch downloads. Post-transfer failures schedule bounded retries, permanent failures stop, and paused/cancelled items are not promoted.
- Provider fetch failures retain failure semantics in downloads and stream preparation. Preparation has elapsed time and a Cancel action.
- A common download presenter in Home and book details, including observed network/Wi-Fi gating. Failed items remain visible, and a full Downloads page lists active work and offline books.
- Actual byte measurements for chunked/unknown-size responses, multipart byte totals, speed/ETA aging, restart and finalization messages, and shared live measurements for the app and notifications.
- Quiet completion/failure notifications that open the affected book, plus a summary link to Downloads.
- Detail observation now carries retry count and cancellation state and removes stale queued messages.

Durable status, failure reason, retry budget, and cancellation continue to use the existing Room fields; this change does not introduce a database migration. High-frequency measurements are transient and deliberately do not restore a stale speed or ETA after process death. It does not add byte-range resume or a provider-status backend.

Validation results are recorded at completion below. Device playback and notification interaction still require a connected emulator/device; none was attached during development.

## Findings

Paths below are relative to `app/src/main/java/com/forgeandfable/`.

| Priority | Finding and user impact | Code evidence |
| --- | --- | --- |
| P0 | Playback errors can leave a stopped player without an explanation. Buffering and reconnecting cannot be distinguished from paused playback by the current UI state. | `domain/player/ForgePlayerManager.kt:55` exposes no loading/error phase. `handleStreamPlaybackError` at line 570 ignores the recovery result. `StreamPlaybackRefreshOrchestrator.kt` returns `true` even when refreshing yields no playable result. `ui/screens/player/PlayerScreen.kt:703` and `ui/components/SharedComponents.kt:704` render play/pause without those states. |
| P0 | A failed item-specific transfer can finish its worker without arranging the next automatic attempt. Recovery then depends on another batch being scheduled. | `ui/screens/detail/BookDetailTransferQueuer.kt:341` enqueues item-specific work. `domain/download/DebridDownloadRetryWorker.kt:123` excludes failed-item retries for that work; its ready-provider branch returns `Completed` after transfer helpers that can call `markFailed`. The batch's retryable list is also captured before pending transfers run. |
| P1 | Provider errors can masquerade as normal preparation indefinitely. Users may wait on an invalid credential or outage while being told the provider is preparing their book. | `domain/download/DebridDownloadRetryWorker.kt:230` and line 294 map failed provider fetches to `WAITING` and preparation copy, outside the failed-download attempt counter. |
| P1 | Failed downloads disappear from the Home queue, while waiting items usually expose only a generic label. | `domain/download/DownloadQueueControlPolicy.kt:isVisibleInQueue` excludes `FAILED`; `ui/screens/home/HomeScreen.kt:613` renders the status label rather than the stored reason. Home caps this list at eight items. |
| P1 | Unknown-length transfers can look stuck on preparation even while bytes arrive. Speed/ETA live in the worker's notification state and are not shared with the in-app queue. | `data/download/AppStorageDownloader.kt:137` reports only a fraction and emits zero for unknown lengths. `domain/download/DebridDownloadRetryWorker.kt:789` reconstructs bytes from that fraction. `DownloadNotificationManager.kt:progressText` calls unknown-size work “Preparing download...”. |
| P1 | Notifications disappear for both success and failure, so a user returning later cannot tell how a transfer ended from that surface. | `domain/download/DebridDownloadRetryWorker.kt:833` routes completion through the same cleanup used by failures; notification taps open the Library without a specific item. |
| P2 | Stream preparation has useful messages but long polling has no shared, actionable operation state. | `ui/screens/detail/BookDetailDebridStreamCoordinator.kt` has separate status strings and up to 60 TorBox / 36 Real-Debrid polls with five-second delays, plus request duration. Progress messages are detail-screen state. |

Existing foundations are useful: durable download percentage, pause/cancel semantics, completed multipart retention, controlled storage finalization, retry policies, and one-shot stream URL refresh with session ownership and position preservation. Extend these rather than replacing the download engine.

## Implementation order

### 1. Make playback failures visible and repair retry handoff

Add an explicit playback phase and safe failure/action model to `PlaybackState`: resolving, buffering, playing, paused, reconnecting, ended, failed. Track the active request identity so a late callback cannot overwrite another book's state. Keep user playback intent separate from `isPlaying`, including audio-focus suppression.

Replace the refresh controller's ambiguous Boolean with outcomes such as recovered, failed, superseded, and not eligible. Publish a terminal failure when recovery cannot help; preserve cancellation and the existing one-refresh limit. Keep book-wide position, part identity, and paused intent intact.

Render a persistent status line in the full player and mini-player, with Retry and a context-appropriate secondary action. Preparation should provide immediate feedback, including when initiated from Home. During buffering, allow users to cancel their play intent without accidentally starting another resolution.

In the worker, decide retry outcome after each transfer from its resulting state. Ensure item-specific transient failures schedule their own continuation. Classify permanent failures before allowing batch recovery; currently worker `markFailed` does not encode retryability, while the failed-row query uses status and count. Keep `DownloadAttemptPolicy` as the policy owner and preserve the existing foreground-promotion policy, locks, and cancellation precedence.

Acceptance: an exhausted URL refresh produces a visible error with Retry; a transient item-specific transfer failure retries without reopening a screen or relaunching the app; permanent errors do not enter automatic retry loops.

### 2. Establish shared download status and honest waiting reasons

Introduce typed download phase, wait reason, failure category, and available actions. Distinguish provider preparation, waiting for Wi-Fi, no connection, Android scheduling, URL resolution, transfer, finalization, retry backoff, paused, failed, and completed. Do not label an authenticated provider request failure as successful preparation.

Persist durable phase/reason, attempt count, phase start/update timestamps, and retry eligibility through the repository. Keep live throughput in a shared observable progress store keyed by item/attempt; persist checkpoints at a bounded cadence. Combine durable intent with scheduler/network evidence when work has not started, since a constrained worker cannot publish its own waiting reason.

Use one presenter for Home, detail, and notifications. Map structured provider/HTTP/network/storage errors to safe copy and actions rather than treating display strings as the control model. Preserve the current retry budget; distinguish provider readiness polling from failed transfer attempts. Surface prolonged preparation with elapsed time and Cancel/Check again, without promising a completion time or endlessly spinning silently.

Example copy: “Waiting for Wi-Fi · resumes automatically”, “TorBox is preparing the files · checked 20 seconds ago”, “Connection interrupted · automatic retry 2 of 5 pending”. Only show a retry countdown when scheduler evidence supports it, and describe it as earliest eligibility rather than a guaranteed start.

Schema work must start from actual version **28** (confirmed in `AppDatabase` and `PROJECT_MAP.md`); `AGENTS.md` and the Room rule contain stale version references. Add a named migration, register it, export the schema, test preservation, and update those references. Review backup sanitization for any new persisted fields.

### 3. Show real transfer activity

Change the low-level progress callback to report actual bytes received and optional total bytes. Include multipart index/count, verified completed-part bytes, current attempt, and last-byte time. Retain actual bytes for unknown-length responses; show “42 MB received · 1.2 MB/s” with indeterminate progress and no invented ETA.

Use the shared progress model in the app and notifications. Age out throughput during no-byte periods so the last good speed cannot remain indefinitely. Use a monotonic clock for live elapsed time. Explain prolonged inactivity without starting another independent retry loop. Reset samples when an HTTP attempt restarts or completed parts are credited.

Distinguish transfer completion from finalization: show “Finishing download” until the file is committed and its database record is usable. Only then show “Available offline”. Be explicit that the present downloader restarts the current temporary file on retry; completed multipart files may be retained. Do not promise byte-range resume without implementing and validating it separately.

### 4. Keep outcomes and recovery actions discoverable

Retain failed items in an attention section with a reason and Retry, Settings, Choose source/file, or Free storage action as appropriate. Provide a full Downloads view reachable from the eight-item Home preview, with active, paused, needs-attention, and recent-completion states. Show the same details on each book.

Replace transfer notifications with quiet terminal outcomes and appropriate actions; distinguish user cancellation from failure. Deep-link to the affected book/download. Keep all status available inside the app when notification permission is absent. A completed audiobook offers Play; other formats offer Open.

Keep “stream ready” separate from “downloaded to this device”. Offer a verified local copy when streaming fails and one exists, or another source / Download when eligible. Preserve the user's delivery preference and listening position; do not silently choose a different edition or start a mobile-data download.

### 5. Validate the complete user journeys

Extend the existing recovery, HTTP integration, download policy, and progress tests with behavior checks, then add focused worker and Compose coverage where necessary:

- Slow first byte and mid-stream buffering show distinct states; delayed callbacks cannot replace a newer book.
- Expired stream refresh succeeds once at the saved position, or fails visibly; pausing during refresh stays paused.
- Item-specific transient failure retries with the screen closed; exhausted and permanent failures remain actionable after restart.
- Provider 401, 429, 5xx, network loss, Wi-Fi gating, and genuine not-ready responses show different reasons and the correct continuation policy.
- Chunked responses report received bytes; a stalled connection loses stale speed/ETA; multipart restart does not exaggerate progress.
- Pause, cancel, worker stop, process death, and finalization cannot revive stale transfer state or expose incomplete files as downloaded.
- Home/detail/notifications agree; terminal items remain discoverable; notification taps reach the correct item; denied notifications do not hide status.
- TalkBack announces phase changes and actions without announcing every progress tick. Large text retains the explanation and recovery controls.

For implementation, run targeted unit tests first, then the unit/lint/build commands in `BUILD.md`. Run migration instrumentation for schema changes. Exercise real Media3 playback on an emulator/device with controlled delayed, chunked, interrupted, and expired-URL responses. Keep diagnostic fixtures local and redact credentials and signed URLs. No backend or analytics is needed.

The first delivery should include steps 1 and 2 plus a minimal persistent player status and failed-download row. Rich transfer detail and the full Downloads view follow once their underlying state is reliable.

## Implementation validation

- Targeted download/playback and related UI policy tests: 473 passed.
- Full debug unit suite: 952 passed, no failures, errors, or skipped tests.
- Debug APK built at `app/build/outputs/apk/debug/app-debug.apk`.
- Debug lint: passed. The combined `:app:testDebugUnitTest :app:lintDebug :app:assembleDebug` run completed successfully.
- `git diff --check`: passed.
- No device/emulator was connected. Remaining device checks: pause during buffering/refresh, switch books during refresh, deny notifications, open completion/failure notifications, and test Wi-Fi loss while viewing Downloads.
