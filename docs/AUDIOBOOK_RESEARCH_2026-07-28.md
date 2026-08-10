# Audiobook product research and 2026-07-28 audit update

## Sources reviewed

- [Android Media3](https://developer.android.com/media/media3) and [background playback](https://developer.android.com/media/media3/session/background-playback): keep playback in a `MediaSessionService`, integrate system controls, and restore item/position/metadata after interruption.
- [Media3 media items](https://developer.android.com/media/media3/media-items): use stable media identities and ordered metadata for editions and chapters.
- [Media3 downloads](https://developer.android.com/media/media3/exoplayer/downloading-media): persist download state and communicate queued, active, completed, failed, pause/resume, and removal states.
- [Android search guidance](https://developer.android.com/develop/ui/views/search) and [Compose SearchBar](https://developer.android.com/develop/ui/compose/components/search-bar): make search prominent, retain useful state, provide recent-query controls where history is stored, and expose readable suggestions.
- [Android accessibility guidance](https://developer.android.com/guide/topics/ui/accessibility/apps): label media actions by purpose, retain 48 dp targets, support scalable text, and verify complete flows with TalkBack.

## Findings

The current application already implements the highest-value audiobook foundations: Media3 background playback, chapters, persisted progress and speed, sleep timers, bookmarks, recommendation-first acquisition, durable download retry/resume, explicit provider stages, library search, and local-first ownership.

The audit identified these remaining priorities:

1. **Safe remote scraper onboarding.** URL imports were fetched and persisted immediately after validation. A review step is important because scraper configurations define network requests and should not become active without an explicit trust decision.
2. **Device integration coverage.** Unit tests are broad, but no Android instrumentation suite currently verifies real Room migrations, WorkManager recovery, MediaSession behavior, or Compose navigation.
3. **Structured release metadata.** Narrator, language, abridged status, bitrate, and edition completeness are not consistently modeled, limiting recommendation explanations.
4. **Provider diagnostics.** Dedicated debrid connection tests and richer safe error bodies would reduce setup friction.
5. **Search history and suggestions.** Useful but lower priority than acquisition reliability; any implementation needs a visible clear-history action for privacy.

## Change selected

This batch completes the safe scraper-import journey:

1. Fetch remote JSON only from an HTTPS public target through the public-only DNS client.
2. Bound the response to 5 MiB and the complete call to 15 seconds.
3. Refuse redirects rather than allowing an unchecked redirect target.
4. Parse and validate the configuration without saving it.
5. Present its name, description, and source URL for review.
6. Persist and activate it only after the user explicitly chooses **Add source**.

No database schema or dependency changes are required. Existing scraper behavior and manual JSON import remain available.

## Validation limitations

The repository requires JDK 17 and Android SDK 36. This Windows environment currently has no `java` executable and the documented Linux `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64` does not exist, so Gradle compilation and tests cannot run here. Static diff and whitespace checks remain available; full commands to run in a configured environment are documented in `README.md` and `BUILD.md`.
