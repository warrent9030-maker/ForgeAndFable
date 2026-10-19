# Lifetime purchase and trial implementation (unreleased draft)

## Do not merge or release until the rollout prerequisites are complete

This branch does not change the currently distributed free closed-test build. It introduces new-session access gates and must not be rolled out to current testers before their complimentary production lifetime redemption is ready. No Play Console setting, upload, product, tester, purchase, publishing or release action is performed by this change.

The intended product is `lifetime_unlock`, a non-consumable with a $10 USD base price. WAR-11 must independently confirm that the product is active, that regional pricing is reviewed, and that license testers are configured separately from closed-test membership. An existing closed-test upload does not prove it includes Billing 9.1.0 or the BILLING permission. Any required signed billing-enabled AAB upload remains a separate, owner-controlled action.

Set the public Play app licensing verification key through `-PPLAY_BILLING_PUBLIC_KEY=<base64 public key>` only after confirming the app/product setup. This is a public RSA verification key, never a service-account credential or Developer API secret. Missing/invalid keys disable purchases and restore verification; they do not grant lifetime. Debug package variants cannot launch real purchases. No developer unlock flag or hardcoded tester entitlement is present. Local trials remain testable without a Play key.

## Offer and access

- Free install; exactly 30 × 24 hours from an explicit, idempotent Start free trial action
- One-time lifetime purchase before, during or after trial; only a fresh Play-provided localized price is displayed
- No subscription or automatic charge; books and external provider subscriptions are not included
- Expiry gates new reading/listening sessions only. Library management, imports, downloads, progress, backup and export remain available
- Same-item/mode session leases are process-local. Reader navigation lifetime and actual Media3 play boundaries enforce the policy across phone, notification/Bluetooth and Android Auto
- Lifetime access is cached indefinitely offline. Only a successful complete ownership query without verification errors reconciles ownership away; errors/unsupported/unavailable queries do not
- Missing ownership uses neutral purchasing-account guidance. BillingClient cannot distinguish account selection from a refund or identify the human account

## Persistence and security limits

`data/billing/EntitlementRepository` serializes durable changes. Trial start, effective clock and lifetime/acknowledgement records are committed atomically. The complete versioned envelope is AES-GCM encrypted with an Android Keystore key at `context.noBackupFilesDir/billing/entitlements.v1.enc`; both final and temporary files are excluded from Android cloud backup and device transfer by that directory's platform contract. These records are outside Room and all manual library-backup DTOs, so library restore cannot transfer or reset access.

The clock combines UTC, elapsedRealtime and a positive boot identity. Same-boot elapsed time includes sleep; rollback cannot decrease recorded effective time. A forward date jump may expire a trial permanently. Reboot after clock rollback cannot prove powered-off duration. Reinstall/data clear may reset an unpaid trial; these accepted local-only limits do not add fingerprinting, accounts, telemetry or a backend.

Purchased payloads require exact-byte local RSA signature verification, matching package/product, PURCHASED state and a nonempty token. Promo purchases do not need an order ID. Pending purchases grant nothing. The lifetime product is never consumed. Client-only verification cannot provide server-equivalent fraud prevention, real-time revocation or guaranteed acknowledgement while absent/offline.

Verified grants and acknowledgement obligations persist together; network-constrained WorkManager retry work is scheduled before grant. If scheduling is unavailable, verified access and the durable acknowledgement obligation are still retained, immediate/foreground acknowledgement is attempted, and the UI warns when background recovery cannot be scheduled. Retry uses bounded exponential backoff, foreground/reconnect reconciliation and idempotent processing. Incomplete acknowledgements remain visible with retry guidance. Google may refund purchases not acknowledged within its deadline; the app never promises otherwise. Tokens, signed payloads and order details are excluded from UI and logs.

## Verification ledger

98 focused billing JVM tests, 12 playback-policy tests and 13 EPUB/security/navigation tests passed locally. Actual-API compilation of the billing gateway/worker/storage/DI and gated Player also passed; this substitutes no AGP/device evidence.

Focused JVM runs use the actual production/test Kotlin sources, JDK 17 and matching coroutine/serialization dependencies. They cover trial boundaries/clock changes/concurrent activation, session leases, corruption/atomic-store failures, offline ownership/reconciliation, acknowledgement state, generated RSA signatures and original lawful EPUB fixtures. See the draft PR for exact final counts and CI commit evidence.

Full unit/lint/debug/release/R8 checks are required by BUILD.md and repository CI. The API 35 emulator suite also runs the actual gated-Player and purchase-screen semantics/2× font-scale tests alongside Room migrations. See the PR for exact-commit CI evidence. A local focused JVM pass is not a complete Android build or device/Play pass.

The following remain NOT EXECUTED and are release gates under WAR-16:

- Actual Play success/cancel/decline/pending completion/cancellation, licence-test acknowledgement retry and process death
- Reinstall/new device and purchasing vs different Play account, refund/revocation and offline delayed detection
- Promo redemption in/out of app, including no order ID, and complimentary tester rollout (WAR-25)
- Android Keystore/reboot, interrupted purchase sheet, reader rotation/background, sleep timer, focus interruption, Bluetooth and Android Auto device tests
- Physical-device large-font/TalkBack review, Android backup/device transfer and manual minified-release behavior inspection

Review/update the live public privacy policy for Play purchase queries and the encrypted private entitlement/trial store before rollout; this branch does not publish or replace that policy. Updated support triage is in `provider-outages.md`.

No live customer charge is necessary for the license-test matrix. Do not mark WAR-11 or WAR-16 complete from code tests alone.

## EPUB report (WAR-27)

An original lawful fixture reproduced a current parser defect: literal `+` in an EPUB chapter href was decoded as a form-space. This could cause no-readable-chapters or select a different space-named entry. The narrow URI-path decoding fix preserves literal plus while still decoding percent-encoded spaces, plus and Unicode. The June reporter's exact fixture is unavailable, so this is not evidence that their exact Debrid incident is resolved. Provider import/routing was traced, but no live Debrid transfer or WebView/device reproduction was performed.
