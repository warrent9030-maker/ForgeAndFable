# Audiobook Streaming and Delivery Selection Design

**Date:** 2026-07-28  
**Status:** Approved design awaiting implementation planning

## Objective

Make audiobook streaming a first-class playback workflow. The app must:

1. Let users choose an app-wide default between **Stream first** and **Download/local first**.
2. Default new installations and migrated installations to **Stream first**.
3. Apply that choice to the existing highest-ranked recommended audiobook source.
4. Let users override the default for an individual library item.
5. Let users explicitly stream or download any alternate source shown by the existing source picker.
6. Preserve existing local playback, chapter, progress, MediaSession, and download behavior.

## Product Decisions

- The initial app-wide default is **Stream first**.
- A stream failure never silently starts a download. The user must explicitly choose Download.
- The existing `SourceRecommendationPolicy` remains the authority for the ranked best match.
- The existing “Choose another version” UI remains the alternate-source picker.
- A global preference controls default behavior, while each book may inherit or override it.
- Manual downloads remain available in both modes and retain existing network/provider policies.

## Delivery Preferences

Define a typed `AudiobookDeliveryPreference` with two persisted values:

- `STREAM_FIRST`
- `DOWNLOAD_FIRST`

The singleton `UserSettingsEntity` stores the global preference, defaulting to `STREAM_FIRST`.

`LibraryItemEntity` stores a nullable per-book override:

- `null`: inherit the app default
- `STREAM_FIRST`: stream this book by default
- `DOWNLOAD_FIRST`: prefer its downloaded/local copy or initiate download behavior

A pure `AudiobookDeliveryPreferenceResolver` resolves the effective preference from the global setting and nullable override. Unknown persisted enum values must safely resolve to `STREAM_FIRST` rather than crash.

## Architecture

### 1. Source ranking remains independent

`SourceRecommendationPolicy` continues to rank available audiobook candidates using the existing trust and metadata score. Streaming capability is an eligibility check after ranking, not a replacement ranking system.

For a default action, candidates are considered in ranking order. The highest-ranked candidate that supports the requested delivery operation is used. An explicitly selected alternate is never replaced with a different source behind the user’s back.

### 2. Pure delivery planning

Introduce a small domain policy that builds an `AudiobookDeliveryPlan` from:

- the selected or recommended source;
- the effective delivery preference;
- currently available local media;
- remote/provider metadata.

The plan identifies the requested operation and ordered fallback within that operation:

- `STREAM_FIRST`: remote stream, then an existing valid local copy if no remote stream can be resolved;
- `DOWNLOAD_FIRST`: existing valid local copy, otherwise explicit download-required state.

A failed remote request does not become a download request. A local copy may be used only when it already exists and is valid.

### 3. Stream URL resolution

Add an injected `AudiobookStreamResolver` responsible for converting one exact source candidate into a typed playable stream result.

It supports:

- direct HTTP/HTTPS audio URLs;
- TorBox-backed files by obtaining a fresh provider download URL from existing repository APIs;
- Real-Debrid-backed files by resolving/unrestricting the exact selected link through existing repository APIs;
- multipart sources when durable metadata identifies every audio part and each part can be resolved.

It rejects magnets, torrent landing URLs, unsupported documents, missing provider credentials, empty links, and incomplete multipart sets as non-playable until a provider resolves them.

The resolver returns one of:

- `Playable(urls, stablePartIds, partDurationsMs, refreshDescriptor)`
- `ProviderUnavailable`
- `UnsupportedSource`
- `NoPlayableAudio`
- `ResolutionFailed(message)`

The resolver does not write files, mutate download state, or call `ForgePlayerManager`.

### 4. Playback coordinator

Add an `AudiobookPlaybackCoordinator` used by `BookDetailViewModel`, `LibraryViewModel`, and `CarMediaSessionCallback`. It:

1. resolves the effective delivery preference;
2. selects the ranked recommendation unless given an explicit alternate;
3. creates the delivery plan;
4. resolves fresh remote URLs when streaming;
5. invokes `ForgePlayerManager.loadAndPlay` with correct multipart metadata and persisted progress;
6. exposes typed failure information to the calling surface.

This removes the duplicated local/remote URL precedence currently implemented by each playback entry point.

`ForgePlayerManager` remains the owner of Media3 playback, chapters, progress, speed, sleep behavior, and playback descriptors. It does not become responsible for source discovery or provider authentication.

### 5. URL refresh

The active streaming descriptor stores enough non-secret source identity to resolve a fresh URL. Provider tokens remain in the existing token store and are not serialized into descriptors or logs.

When Media3 reports an HTTP authorization/expiry-style playback error for the active remote source, the coordinator performs at most one fresh resolution for that playback attempt, reloads the playlist, and seeks to the previous book-wide position. If refresh fails or the retried URL fails, playback stops and the UI exposes the failure.

General network loss remains a normal Media3 buffering/error condition and does not trigger an unlimited resolve loop.

## User Experience

### Settings

Add an **Audiobook default action** selector:

- Stream first
- Download/local first

The setting is saved with existing settings persistence and takes effect for books without an override.

### Book detail

Add a per-book selector:

- Use app default
- Stream first
- Download/local first

The primary audiobook action uses the effective preference and the highest-ranked eligible recommended source.

For the recommended card and every alternate source card, expose explicit actions:

- **Stream** — resolves and plays that exact source;
- **Download** — invokes the existing `addSource` provider/download flow.

The existing “Choose another version” disclosure remains the way to browse alternates. Source cards clearly indicate when Stream or Download is unavailable.

While resolving, disable duplicate actions for that source and show progress. On failure, retain the source list and show actionable choices: Retry Stream, Download this source, or Choose another version.

### Library and car playback

Playing a downloaded item honors its effective preference. `DOWNLOAD_FIRST` uses the valid local copy. `STREAM_FIRST` tries its durable remote/provider identity first and uses an existing local copy only if no remote stream can be resolved.

If a library item lacks durable remote identity, stream-first playback uses a valid local copy if present; otherwise it reports that a stream source must be selected from book details.

Car playback cannot open the alternate picker, so it plays the stored/default source plan and returns a normal MediaSession failure if neither remote nor local playback is available.

## Persistence and Compatibility

Create Room migration 23→24:

- add a non-null global delivery preference column to `user_settings`, default `STREAM_FIRST`;
- add a nullable per-book override column to `library_items`.

Update the Room schema snapshot and migration registration.

Add both fields to backup DTOs and import/export mappings. Defaults must allow older backups to import safely. Existing backups without the fields import as global stream-first and per-book inherit.

Persist source identity needed for URL refresh without persisting access tokens or ephemeral signed URLs as the durable authority. Existing rows remain playable through local fallback.

## Error Handling and Privacy

- Never log provider tokens or signed stream query parameters.
- Convert provider/API exceptions into user-safe typed errors.
- Do not silently initiate downloads.
- Do not loop indefinitely when refreshing expired URLs.
- Do not treat an arbitrary non-audio HTTP page as playable media.
- Preserve current playback position when refreshing a URL.
- Keep source-selection failures scoped to the selected book/source; do not corrupt download state.

## Testing

### Pure unit tests

- Global default is stream-first.
- Per-book override wins over global preference.
- Stream-first selects remote playback, then an existing valid local fallback.
- Download-first selects local media, otherwise returns download-required.
- Explicit alternate selection remains exact and is not replaced by the recommendation.
- Ranked default selects the highest-scored eligible candidate.
- Direct, TorBox, Real-Debrid, and multipart stream resolution.
- Unsupported magnets/pages, missing credentials, and incomplete multipart sources return typed failures.
- Refresh occurs once, reloads at the previous position, and does not loop.

### Persistence tests

- Migration 23→24 applies both columns and defaults existing rows correctly.
- New global and per-book preferences round-trip through Room.
- Backup serialization/import preserves preferences.
- Older backup JSON imports with safe defaults.

### View-model/UI tests

- Primary action follows the effective preference and recommended source.
- Stream and Download actions target the exact selected alternate.
- Resolving state prevents duplicate requests.
- Failure presents retry/download/alternate options without auto-download.

### Integration and build verification

- Media3 plays a controlled HTTP audio source through the coordinator.
- Multipart HTTP playback preserves order and book-wide seeking.
- Expired URL refresh preserves position.
- Existing local playback, source recommendation, download policy, backup, migration, and player tests remain green.
- Run unit tests, Android migration tests where an emulator/device is available, lint/compile, and a debug build using JDK 17 and a version code above the latest release.

## Out of Scope

- Redesigning the trust-score weights or scraper ranking formula.
- Background caching of streamed content.
- Automatic quality adaptation across multiple encodes.
- Automatically downloading after stream failure.
- Replacing current TorBox/Real-Debrid download orchestration.
- A new source browser inside the player screen.

## Acceptance Criteria

The feature is complete when:

1. A fresh or migrated installation defaults to stream-first.
2. Settings can switch the app default between stream-first and download/local-first.
3. A book can inherit or override the app default.
4. The primary action operates on the existing ranked best match.
5. Every eligible alternate source can be explicitly streamed or downloaded.
6. Direct and configured provider-backed streams play through Media3, including resolvable multipart audio.
7. Expired provider URLs receive one position-preserving refresh attempt.
8. Failures are actionable and never cause a silent download.
9. Library, detail, and car playback use the same delivery policy.
10. Room migration, backup compatibility, focused tests, regressions, and the debug build are verified.
