# Third-party provider outages

Forge & Fable does not run a backend, status page, or telemetry pipeline. When TorBox, Real-Debrid, a catalogue, or a custom scraper is down, the device talks to that service directly. This note is the support/incident playbook for those failures: what still works locally, what the app already retries, how to tell an outage from a credential problem, and what not to collect.

Keep this file aligned with `SourceErrorPresenter`, `DownloadAttemptPolicy`, `AudiobookStreamFailureMessages`, and `StreamPlaybackErrorPolicy`. Those objects are the source of truth; this document describes them.

## First question: is the library itself broken?

Usually no. Room remains the source of truth. A provider outage must not be treated as data loss.

Still available without that provider (in billing-enabled builds, new reading/listening sessions also need an active trial or confirmed lifetime access):

- Opening already-downloaded ebooks and audiobooks, resume position, bookmarks, collections, and local search.
- Local file import.
- Manual backups (they omit credentials and signed provider URLs).
- Playback of a file that is already on the device.

Blocked or degraded until the provider recovers:

- Discover/search results from that catalogue or scraper.
- New TorBox / Real-Debrid streams and downloads.
- Metadata refresh that needs Audible, Open Library, or Google Books.
- Kindle export, which still depends on the user’s email app after the file is prepared.

If a downloaded title will not open, check the app-access message first. A trial-expiry or purchase-recovery message is not a TorBox/Real-Debrid outage. If access is allowed and the file still fails, investigate the local file/reader path.

## Triage: outage vs credentials vs the user’s network

Ask what the app showed. Friendly copy is produced on-device; raw HTTP bodies are hidden when they look like status codes or parser dumps.

| What the user sees | Treat it as | What to try |
| --- | --- | --- |
| “Source provider is temporarily unavailable. Try again later.” | Provider 5xx / “unavailable” | Wait. Do not rotate API keys. |
| “Source authorization failed. Check the provider settings.” | 401/403 or a missing/expired token | Re-enter the key in Settings. Confirm the provider account is still valid. |
| “Source could not be reached. Check your connection and try again.” | Device network or DNS | Wi-Fi/cellular, VPN, private DNS. Other apps should fail similarly. |
| “Source took too long to respond. Try again later.” | Timeout (often a slow or overloaded provider) | Retry later. Same as a soft outage. |
| “Source is rate-limited…” | 429 | Wait the stated interval. Do not hammer Retry. |
| “TorBox is unavailable. Check its settings and try again.” / same for Real-Debrid | Stream path could not use that provider (missing token or the resolver returned unavailable) | Settings first, then the provider’s own status. Local files still play. |
| “Enable TorBox or Real-Debrid in Settings, then try Stream again.” | No debrid provider is configured | Not an outage. |
| “Debrid is still preparing this torrent. Tap Stream again in a moment.” | Provider accepted the magnet; files are not cached yet | Wait and retry Stream. This is normal cache fill, not a site-wide outage. |
| Download stays on Waiting / Retrying, then Failed after several automatic attempts | Transient transfer errors exhausted the retry budget (5 automatic attempts) | Manual Retry. If it fails immediately with 401/403, it is credentials. If it fails with 5xx, it is the provider. |

Do not ask the user to paste API keys, bearer tokens, or signed CDN URLs into chat, issues, or email. The app redacts those from logs. A screenshot of the **friendly** error line is enough.

## What the app already does

### Downloads (TorBox / Real-Debrid)

`DownloadAttemptPolicy` retries I/O failures, timeouts, 429, and 5xx, up to five automatic attempts with backoff. 404 and 401 are permanent: the worker stops and the row stays Failed until the user taps Retry (which resets that budget).

Foreground downloads will not start without connectivity, and they stay on Wi-Fi unless Settings allows mobile data (`AutoDownloadPolicy`).

A paused download is not an outage. It stays paused across process death until the user resumes it. Failed items remain in the Home queue and Downloads page with an explanation; an automatic retry pending message is distinct from a terminal failure. Provider request failures are not reported as normal file preparation.

### Streams

Expired/unauthorized HTTP audio (401/403/404) gets **one** descriptor refresh (`StreamPlaybackErrorPolicy`). A second failure is shown persistently in the player and mini-player; the full player offers Retry and a route to book details for another source or download. Buffering, audio-focus waits, and stream refresh have distinct messages. It is not retried in a loop.

HTTPS is required for remote playback in release builds. A cleartext stream URL is a policy failure, not a provider outage.

### Catalogues and scrapers

Discover can fall back to sample Open Library rows when a live feed fails; that is degraded catalogue, not an empty library.

Custom scraper search/test errors go through `SourceErrorPresenter`. Sources → Test is the right check for “is this scraper host up?” Background `SyncWorker` retries when every configured scraper fails; a single healthy source is enough for that run to succeed.

### Kindle

Send-to-Kindle prepares a local attachment and hands it to the user’s email app. Failures after that point are the email provider or Amazon, not Forge & Fable.

## Trial and Google Play access checks

This section applies to the billing-enabled build described in [BILLING_IMPLEMENTATION.md](BILLING_IMPLEMENTATION.md). It does not retroactively change the currently distributed free closed-test build.

- A free trial starts only when the user taps Start free trial and lasts exactly 30 × 24 hours. Browsing, importing or updating the app does not start it
- When the trial ends, only new reading/listening sessions are gated. An already authorized session can finish under the documented session rules. Library management, local files, progress, imports, download management, backups and exports remain available
- Confirmed lifetime access remains usable offline. A failed or unavailable Play ownership query must not remove it
- A successful ownership check with no matching purchase can reflect a different Google Play account or a refund/revocation. The app cannot identify the account or distinguish these cases; use neutral purchasing-account and Restore guidance
- Pending payment is not purchased access. Do not advise a second purchase while pending; check the existing Play transaction and use Restore
- If purchase confirmation is incomplete, connect and use Restore/Retry promptly. Acknowledgement recovery is best effort; do not promise it completed or that Google will not refund an unacknowledged purchase
- If access storage is unreadable, the app preserves library data and offers recovery. Do not suggest clearing app data as a routine fix or promise a fresh trial
- Correcting the device date/time does not reset a recorded expiry after a major forward clock jump. Explain this calmly; do not accuse the user of fraud

For support, collect the app build, Android version and friendly visible status only. Never ask for purchase tokens, signed purchase payloads, promo codes, credentials or order details in chat/issues. A library backup cannot transfer lifetime access; restore genuine ownership with the purchasing Play account.

The live public privacy policy needs review and an update for Play purchase queries and the private entitlement/trial store before rollout. This support note is not a published policy change.

## Provider checklist

Confirm the user’s report against the provider’s own status/status Twitter/status page before changing app code.

| Integration | Needs a user credential? | Typical blast radius |
| --- | --- | --- |
| TorBox | Yes (API key in Keystore-backed prefs) | Search via that source, stream, download |
| Real-Debrid | Yes (API token, same store) | Same |
| Custom scrapers | Optional; secrets in `EncryptedScraperSecretStore` | Only that source’s search |
| Audible catalogue | No Forge & Fable login | Metadata/search for Audible-shaped results |
| Open Library | No | Discover ebook feeds and some metadata |
| Google Books | No | Discover/search metadata |
| Kindle / email | Address in Settings; send is via the user’s mailer | Export only |

Forge & Fable cannot distinguish “TorBox is down for everyone” from “this user’s key was revoked” except by the HTTP class above. 401/403 → credentials. 5xx/unavailable → outage. Mixed reports of both usually mean the provider is failing closed on some edges.

## What support should not do

- Do not add a Forge & Fable account, proxy, or status backend to “see outages better.”
- Do not log or store provider tokens, signed URLs, or scraper secrets in order to reproduce the issue.
- Do not tell the user to clear app data as the first step; that destroys the local library and Keystore-backed credentials.
- Do not treat a single scraper failure as an app-wide outage.

## After the provider recovers

No server-side incident ticket exists. On the device:

1. Retry the failed search, Stream, or download. Manual Retry on a Failed download resets the automatic budget.
2. If authorization had failed, re-enter the key only if 401/403 continues after the provider is healthy.
3. Local progress is unchanged. There is nothing to “resync from the cloud.”

If many users still fail after the provider is healthy, look at a recent app release (debug alpha vs unsigned release APK) and at whether remote HTTPS/cleartext policy or a scraper contract changed. Those are app bugs, not third-party outages.

