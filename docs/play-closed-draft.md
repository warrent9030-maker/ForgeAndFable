# Manual Play closed-testing draft

This is prepared code, not an enabled or dispatched release. No Play/Google/GitHub access setup is performed by this change. `.github/workflows/play-closed-draft.yml` only runs by manual dispatch from main. Existing CI and debug GitHub releases are unchanged.

## Safety contract

- Full approved commit must equal workflow SHA, checkout SHA and current main. `PLAY_APPROVED_SHA` must independently match; dispatch input alone cannot approve a commit. Latest main push runs of both `build.yml` and `semgrep.yml` must have succeeded. Approval/main/checks are checked again after building and before commit.
- Only `com.forgeandfable`, only an explicitly configured existing **custom closed** track, only a `draft` release. Reserved tracks (including generic `alpha`/`beta`) and form-factor-prefixed tracks are rejected. Configure the exact API ID after confirming its Closed testing designation in Console; the tracks response itself does not expose that designation.
- Target must have no releases. This deliberately refuses to overwrite existing drafts or served releases. Later uploads require a separately reviewed preservation policy or handling the existing release in Console; do not delete an active release merely to satisfy this workflow.
- Requested version must exceed every version visible across all tracks, APKs and bundles, plus an explicit historical high-water mark. Codes must be positive and at most 2,100,000,000. No GitHub run-number assumption. Versions used by deleted, expired, unsuccessful or concurrent external uploads might not be visible through edits: maintain the historical floor and never reuse any attempted upload code.
- One repository-wide concurrency group serializes workflow runs without cancelling a running upload. Console and other tools are outside that lock: coordinate all publishers, and stop rather than retry after a conflict.
- Build runs unit tests, release lint and signed release AAB/R8. `jarsigner` verifies all entries; signer certificate SHA256 must match the enrolled upload certificate. An unsigned R8 artifact from ordinary CI is never reused.
- Commit always includes `changesInReviewBehavior=ERROR_IF_IN_REVIEW` and `changesNotSentForReview=true`. There is no fallback, review cancellation, automatic review submission, production promotion, listing update, tester update or track creation. Draft status is the primary no-distribution guard. The API's review guard is atomic at commit; in-review changes cause failure even if review began during the build. A bundle may have been uploaded into our temporary edit before this guard rejects commit.
- On failure, only this run's edit is deleted. A lost commit response is uncertain: inspect Console and preserve the consumed version code before any retry. No automatic retry is attempted. Artifact archival after commit can also fail independently; inspect Console before rerunning.

Google documents [the review guard and unsafe default](https://developers.google.com/android-publisher/api-ref/rest/v3/edits/commit), [draft status](https://developers.google.com/android-publisher/api-ref/rest/v3/edits.tracks#Status), and [draft release creation](https://developers.google.com/android-publisher/tracks). Guidance verified 10 October 2026. `changesNotSentForReview` alone is not a no-cancellation guarantee.

## One-time setup — separate owner authorization required

1. Complete the existing app's Play Console prerequisites and Play App Signing enrollment manually. Confirm package, upload certificate, exact custom Closed testing track ID, existing releases, outstanding reviews and historical highest attempted version code. This workflow cannot bootstrap a new app or choose a track for you.
2. Enable the Android Publisher API in an owner-approved Google Cloud project. Use a dedicated service account, no exported JSON key. Follow [Google's API setup](https://developers.google.com/android-publisher/getting_started) and [auth action WIF instructions](https://github.com/google-github-actions/auth#workload-identity-federation-through-a-service-account).
3. Configure a Workload Identity provider with immutable repository/owner ID restrictions for this repository, `ref == refs/heads/main`, and the exact `workflow_ref` for `.github/workflows/play-closed-draft.yml@refs/heads/main`. Do not trust repository name alone or wildcard workflows/branches. Grant its restricted principal `roles/iam.workloadIdentityUser` on this service account only. The action requests a short-lived impersonated access token with Android Publisher scope; no Cloud project editor/owner grant is needed for the uploader. Check your organization policies allow the requested token lifetime; expiry fails the run safely.
4. Invite that service-account email in Play Console Users and permissions with app access **only to Forge & Fable**, `View app information (read-only)` and `Release apps to testing tracks`. Do not grant production release, store presence, finance, account admin, or testing-track management. Confirm these minimum grants work under current Console rules; do not broaden them on a failed run. [Google's permission reference](https://support.google.com/googleplay/android-developer/answer/9844686) describes the grants. Play permissions are app-scoped, not per custom track; workflow policy enforces the track restriction.
5. Store the existing upload keystore as repository secret `PLAY_UPLOAD_KEYSTORE_BASE64`; store passwords and alias as `FORGE_RELEASE_STORE_PASSWORD`, `FORGE_RELEASE_KEY_ALIAS`, `FORGE_RELEASE_KEY_PASSWORD`. Base64 is encoding, not encryption: transfer directly into GitHub Secrets without logging or committing it. Never use the committed debug keystore. Offline upload-key creation/recovery is a separate owner action if no enrolled upload key exists.
6. Set repository variables `PLAY_WIF_PROVIDER`, `PLAY_SERVICE_ACCOUNT`, `PLAY_CLOSED_TRACK`, `PLAY_UPLOAD_CERT_SHA256` (64 hex digits, optional colons), `PLAY_VERSION_CODE_FLOOR` (highest historically attempted code), and `PLAY_APPROVED_SHA` (full reviewed main SHA). Keep the floor updated after **every attempted** upload. The signing file is materialized with mode 0600 in runner temp, then removed even on failure. Signed builds disable Gradle configuration and build caches to avoid persisting signing inputs or reusing signed outputs.
7. Restrict who can change repository variables, workflows and secrets or dispatch Actions. A trusted maintainer approves the exact main SHA by setting `PLAY_APPROVED_SHA` separately from the dispatcher. This is the primary human authorization process, not a cryptographic separation from repository admins: admins who can alter workflow/variables can bypass it. Required-reviewer environment gates may be unavailable on private repository plans; an optional supported environment gate can strengthen this process but is not its sole guard.

No setup values have been inspected or configured by this task. Restrict signing secrets to this repository and audit main/workflow changes before enabling federation. An authorized dispatcher with access to arbitrary modifiable workflows is within the trust boundary.

## Manual run — separately authorized later

1. Publish and merge the reviewed workflow through a separately approved PR. Wait for all main push checks. Review current main, set independent SHA approval, confirm track is empty, and select a fresh version above the historical floor and all Play artifacts.
2. In Actions choose **Manual Play closed-track draft**, branch **main**, exact approved SHA and version. Dispatch only after explicit upload authorization. Do not dispatch this workflow as a dry run: it writes a draft when configured.
3. Inspect the resulting draft in Play Console and archive AAB/mapping from the workflow artifact (14-day retention). The draft does not serve testers. Any send-for-review, rollout, production release or listing action remains a separate manual decision.
4. If a review already exists, wait for it to finish; do not cancel it to make the automation pass. For any failure or timeout inspect Console, reserve the attempted code and reapprove a new run only after identifying its state.

## Offline verification

```sh
python3 -m unittest discover -s scripts/play/tests -v
PYTHONPYCACHEPREFIX=/tmp/forge-play-python python3 -m py_compile scripts/play/release.py
# If available:
actionlint .github/workflows/play-closed-draft.yml
```

Tests mock all Play/GitHub requests and never authenticate, create credentials or upload. The `publish` CLI is live; only call it from the authorized workflow. Tests cover forbidden/missing/nonempty tracks, monotonic codes and bounds, independent SHA approval, main-only dispatch, draft payload, review error with no fallback and own-edit cleanup, and signature failure before upload.
