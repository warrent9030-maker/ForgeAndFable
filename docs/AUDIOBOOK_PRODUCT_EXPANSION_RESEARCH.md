# Audiobook Product Expansion Research — 2026-07-28

## Scope and method

This document records the product audit and external research used for the `feature/audiobook-product-expansion` release. It supplements, and does not claim, the pre-existing uncommitted `docs/AUDIOBOOK_RESEARCH_2026-07-28.md` work.

The audit covered navigation, screens, Room entities and migrations, repositories, player/service/session code, download workers, local import, storage, backup, tests, Gradle, CI, TODOs, and recent history. External evidence was checked against Android guidance, maintained open-source projects, public product documentation, issue trackers, and Reddit discussions.

### Research limitations

Direct Reddit endpoints returned verification, HTTP 403, or HTTP 429 in this environment. Reddit titles, URLs, and approximate dates below were therefore collected from indexed search results. Live scores and comment totals were not available and are not inferred. Strength is based on independent-thread count and recurrence across communities. Audible and Storytel help pages were also inaccessible, so no unsupported product claims are attributed to them.

## Baseline

- Branch baseline: `fab5ec1f21678465f48812622d7a9ef0d81029d6`.
- Architecture: Kotlin, Compose Material 3, Hilt, Room 20, coroutines/Flow, Media3, WorkManager, Retrofit.
- Toolchain: AGP 8.12.3, Kotlin 2.0.21, Gradle 8.14.5, JDK 17, compile/target SDK 36, minimum SDK 26.
- Tests: 74 JVM test files and no instrumentation test tree at audit time.
- Baseline validation attempted: `./gradlew clean test lint assembleDebug -PversionCode=225`.
- Baseline result: Gradle could not start because `JAVA_HOME` was unset and no `java` executable was available. Android emulator preflight also found no SDK, adb, emulator, or Java.
- Static baseline: `git diff --check` passed.

## Existing product audit

### Working capabilities

- Four bottom tabs: Library, Discover, Sources, and Stats; Settings and Search are reachable from Library.
- Metadata discovery and catalog search, local-library search, book details, scraper/provider acquisition, TorBox and Real-Debrid integration.
- Local EPUB, PDF, MOBI, and audiobook import.
- Library collections, bulk actions, metadata editing, series grouping, and search.
- Continue Reading/Listening based on persisted progress.
- Media3 background playback, notification/lock-screen controls, chapters, multipart book timeline, persisted progress, default and per-book speed, rewind-after-pause, bookmarks and notes, sleep timer, chapter-end timer, fade-out, loudness normalization, and listening sessions.
- Durable WorkManager debrid retry path with foreground progress, restart recovery, cancellation checks, and multipart completed-part reconciliation.
- Storage usage and removal while retaining metadata.
- Manual backup/restore of library, progress, settings, sources, speed overrides, bookmarks, and highlights.
- Reading/listening statistics and goals.

### Partial or unreliable capabilities

- Android Auto exposes a browse tree but does not clearly resolve selected library IDs to playable media and progress.
- Progress survives restart, but the active player/queue is not restored after process death.
- Some direct ViewModel download paths duplicate the durable worker path.
- Backup omits collections, chapters, listening sessions, and bulk export jobs.
- Discover can show hard-coded fallback titles after a feed failure without sufficiently distinguishing cached/sample content.
- Empty-library onboarding is a useful panel, not a persisted first-run setup workflow.
- Room migrations are tested as emitted SQL rather than real on-device migration/reopen flows.
- Download notification extras are produced but not consumed for deterministic navigation.

### Broken or severe reliability risks

- Storage clearing can clear database state even when file deletion fails.
- Imports and managed downloads share a storage root, so a broad clear action can remove imported files.
- Failed local imports can leave partial final-named files.
- Process-local download cancellation can be lost on process death.
- Playback progress tracking starts from `MainActivity`, not the service/application lifecycle.

## Product capability matrix

| Product area | Existing | Partial | Missing | Broken |
| --- | --- | --- | --- | --- |
| Home | Continue tab and library grid | No unified activity overview | Recently added/played/download dashboard | — |
| Discovery | Catalog browse/search | Failure fallback clarity | Durable personalized/recent discovery | — |
| Search | Local and catalog search exist separately | Ambiguous global vs local scope | Search history, suggestions, privacy controls | — |
| Library | Grid, search, series, bulk actions | Completion is not a user-selectable persistent view | Persistent All/In progress/Finished filter | — |
| Series | Grouped shelves/dialog | No dedicated rich series route | Next-book workflow | — |
| Authors | Metadata displayed | No author browse route | Author pages/following | — |
| Narrators | Weak metadata support | Narrator not consistently modeled | Narrator pages/filtering | — |
| Collections | Persistent built-in/custom collections | Backup omissions | Tags/custom covers/order controls | — |
| Downloads | Durable worker plus direct paths | Two transfer owners | Scheduling/chapter-selective downloads | Cancellation durability |
| Storage | Usage scan and clear controls | DB-led scan only | Missing-file detection/repair | Failed-delete state divergence |
| Playback | Rich audiobook controls | No process-death restoration | Configurable skip intervals, active-timer extension | Auto selection path incomplete |
| Bookmarks | Persistent notes/jump/delete | No hardware shortcut/export | Search/export/last-bookmark shortcut | — |
| History | Listening sessions feed Stats | No position event log | Playback-position recovery history | — |
| Metadata management | Core editing and chapter extraction | Narrator/edition data weak | Cover/narrator/edition correction | — |
| Offline behavior | Local files and durable retry | Direct VM transfers; shared import root | Orphan/missing-file repair | Clear can affect imports |
| Settings | Providers, player, reader, goals, storage, backup | Very long single screen | Search-history privacy and skip controls | — |
| Accessibility | Many labels and 48dp player targets | No instrumentation/TalkBack journey | Full accessibility validation | — |
| Android integration | MediaSessionService, notifications, browse tree | Auto playback resolution incomplete | Widget/voice actions | Notification route extra unused |

## Candidate backlog

Scoring uses: user value, frequency, Reddit recurrence, friction reduction, product fit, reliability, persistence value, implementation effort/risk, architectural fit, and testability. Priority is High/Medium/Low after balancing those factors.

| Candidate | Area | Problem / evidence | Current limitation | Benefit | Effort / risk | Persistence | Test need | Priority |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Home activity overview | Home | Modern library apps foreground recent and resumable activity | Activity split across tabs | Faster return and awareness | M/L | Derived Room state | ordering/empty/caps | High |
| Recently added | Home | Large libraries need a predictable new-items entry point | Only implicit DB ordering | Find new imports/downloads | L/L | Existing `addedAt` | deterministic ordering | High |
| Recently played | Home | Repeated return is a core audiobook loop | Continue list excludes finished/recent context | Resume recent activity | L/L | Existing `lastOpenedAt` | null/order rules | High |
| Active-download overview | Home/downloads | Offline/download state is a repeated user need | Hidden in item badges/inbox/settings | Immediate progress awareness | L/L | Existing download state | state classification | High |
| Completion filter | Library | Smart ABP and users distinguish unread/in-progress/finished | `isFinished` exists but no persistent filter | Intentional library browsing | L/L | Preference | filter + recovery | High |
| Search history/suggestions | Search | Fast repeated lookup; Android guidance supports recent-query controls | No history | Less repeated typing | M/L | Local preference | dedupe/bound/privacy | High |
| Playback position event log | History | Repeated progress-loss complaints | One current checkpoint only | Recover accidental jumps | M/M | Room event log | prune/restore/concurrency | High |
| Configurable rewind/forward | Playback | Spotify uses ±15s; Android Auto users request safe controls | Both hard-coded to 10s | Match listening style and controls | M/L | Preference | bounds/labels/actions | High |
| Extend active sleep timer | Playback | Sleep-timer reliability/recovery recurs in user feedback | Replace or cancel only | Stay listening without rebuilding timer | L/L | Active session | no-op/end-chapter/time math | High |
| Process-death playback restoration | Playback | OSS progress/session regressions | Position survives, player does not | Seamless restart | H/H | Durable descriptor | kill/service/controller | High |
| Android Auto playable selection | Android | 6+ Reddit driving threads; Android car guidance | Browse-only seam | Safe driving playback | H/H | Existing progress | MediaController/DHU | High |
| Missing-file detection/repair | Storage | Scoped storage and moved-file issues recur in Voice issues | Scan trusts DB state | Explain and repair stale records safely | M/L | Room correction | missing/partial/repair | High |
| Separate imports/download storage | Offline | Clear action currently risks imported files | Shared root | Protect user-owned imports | M/M | Path migration | legacy migration/failure | High |
| Atomic local import | Import | Partial copy can orphan final files | Direct final write | Reliable import | M/L | Filesystem | interrupted/corrupt/space | High |
| Unified worker downloads | Downloads | Current direct transfer paths can die | Two owners | Durable behavior everywhere | H/M | Room/WorkManager | restart/cancel/retry | High |
| Backup collections | Backup | Organization disappears on restore | Cross-refs omitted | Portable library organization | M/M | Backup v2 | ID remapping/merge | High |
| Backup chapters/history | Backup | Chapter/stat history omitted | Payload incomplete | Higher fidelity restore | M/M | Backup v2 | backward compatibility | Medium |
| Author pages | Library | Common browse expectation | Author is text only | Explore owned catalog | M/L | Derived state | Unicode/sorting/empty | Medium |
| Narrator model/pages | Library | Audiobook users browse narrators | Narrator inconsistent/absent | Audiobook-specific organization | H/M | Room migration | multi-narrator/edit | Medium |
| Rich series pages/next book | Library | Series organization is recurring feedback | Group dialog only | Sequential listening | M/M | Existing series fields | fractional order/gaps | Medium |
| Archived state | Library | Separate hidden vs deleted workflows | No archive flag | Reduce clutter safely | M/L | Room migration | undo/filter/backup | Medium |
| Tags | Library | Flexible organization requests | Collections only | Cross-cutting organization | H/M | Room relations | duplicates/delete/migration | Medium |
| Cover editing | Metadata | Cover precedence/rescan bugs recur in OSS | URL metadata only | User correction | M/M | Override/cache | precedence/offline | Medium |
| Narrator/edition editing | Metadata | Full-cast/edition distinction requested | Weak model | Correct release identity | H/M | Room migration | rescan retention | Medium |
| Position restore history | Reliability | Progress loss causes abandonment | No prior checkpoint UI | User-controlled recovery | M/M | Bounded Room log | prune/restore | Medium |
| Search federation | Discovery | Search wording can imply catalog scope | Library and catalog separate | One search workflow | H/M | Optional history | partial failures/dedupe | Medium |
| Local folder recursive rescan | Import | Repeated scoped-storage/library-ingestion issues | File picker copies selected files | Maintain large local library | H/H | SAF grants/index | moves/huge trees/cloud | Medium |
| Chapter-selective downloads | Storage | Whole-book download uses more space | Whole release only | Storage control | H/H | Download graph | delete/play/reorder | Low |
| Cross-device progress sync | Sync | Strong user demand | Local-first only, no server contract | Multi-device continuity | H/H | Account conflict log | offline merge/clock skew | Deferred |
| Transcript/caption support | Accessibility | Emerging accessibility need | No text track workflow | Inclusive listening | H/H | Sidecars/index | sync/format/TalkBack | Deferred |
| Home-screen widget | Android | Convenient resume | No widget | One-tap return | H/M | Player snapshot | update/reboot | Deferred |

## Reddit research

### Searches and communities

Search clusters included: audiobook app missing feature; audiobook player feature request; Audible progress lost/listening log; bookmarks/clips/notes; sleep timer; collections/categories; local MP3/M4B; offline/download manager; Android Auto; Audiobookshelf mobile/offline; storage; metadata; Real-Debrid audiobook streaming.

Communities reviewed through indexed results: r/audiobooks, r/Audible, r/audiobookshelf, r/selfhosted, r/androidapps, r/AndroidAuto, r/RealDebrid, r/Piracy, r/Addons4Kodi, and r/tasker.

### Ten recurring needs

| Need | Strength | Evidence and interpretation | Product response |
| --- | --- | --- | --- |
| Reliable resume and recovery | Very strong, 5+ threads | [Listening progress log](https://www.reddit.com/r/audible/comments/xj34lc/we_need_a_log_of_listening_progress/), [find prior position](https://www.reddit.com/r/audible/comments/1dbcpxf/is_there_a_way_to_check_where_i_left_off_on_a/), [jumping chapters](https://www.reddit.com/r/audible/comments/1f523bu/why_tf_does_my_audiobook_keep_jumping_back/), [lost all progress](https://www.reddit.com/r/audible/comments/1qy0jif/audible_just_lost_my_progress_for_every_single/) | Treat progress as high-integrity data; later add bounded restore history |
| Offline-first downloads | Very strong, 7+ threads | [Audiobookshelf release](https://www.reddit.com/r/selfhosted/comments/ua6dqz/audiobookshelf_v201_release_self_hosted_audiobook/), [ABS praise](https://www.reddit.com/r/selfhosted/comments/116qqi6/shoutout_to_audiobookshelf_personal/), [best ABS app](https://www.reddit.com/r/selfhosted/comments/1gz3deo/best_app_for_audiobookshelf/), [Audible offline question](https://www.reddit.com/r/audible/comments/8sv1q4/noob_question_can_i_listen_to_a_book_without_wifi/) | Explicit durable states, repair missing files, safe storage controls |
| Ownership, backup, local files | Very strong, 8+ threads | [Back up books](https://www.reddit.com/r/audible/comments/1g93ynm/reminder_back_up_your_books/), [saving books](https://www.reddit.com/r/audible/comments/13c9lch/downloadingsaving_books_for_idiots/), [third-party Android playback](https://www.reddit.com/r/audible/comments/1i7gzy9/is_there_a_third_party_app_android_that_allows_me/), [owned audiobooks app](https://www.reddit.com/r/androidapps/comments/1m0fcvd/best_app_for_audiobooks_i_own_not_audible_etc_i/) | Preserve metadata/progress and never delete files without explicit intent |
| Android Auto and driving controls | Strong, 6+ threads | [ABS Auto support](https://www.reddit.com/r/audiobookshelf/comments/1b2fh4b/android_auto_support/), [Automotive player](https://www.reddit.com/r/audiobooks/comments/1lq2twb/android_automative_audiobook_player/), [MP3 in Android Auto](https://www.reddit.com/r/AndroidAuto/comments/zaog7g/best_method_to_listen_to_mp3_audio_book/), [Audible Auto help](https://www.reddit.com/r/audiobooks/comments/tuxxc5/android_auto_and_audible_help/) | Configurable large skip actions now; complete playable Auto selection later |
| Bookmarks and notes | Strong, 6+ threads | [Bookmarks location](https://www.reddit.com/r/audible/comments/1lpq68q/where_did_bookmarks_go/), [bookmark use](https://www.reddit.com/r/audible/comments/1cakq9w/what_do_you_do_with_audible_bookmarks/), [play last bookmark](https://www.reddit.com/r/audible/comments/1i6781n/feature_request_play_from_last_bookmark/), [remote bookmark](https://www.reddit.com/r/audible/comments/1avp86r/use_remote_button_to_bookmarkclip_while_listening/) | Existing persistent notes retained; hardware/export improvements deferred |
| Accurate chapters/M4B | Strong, 4+ threads | [Separated chapter files](https://www.reddit.com/r/audible/comments/1785gw5/how_do_i_get_separated_chapter_files/), [M4B support](https://www.reddit.com/r/androidapps/comments/9c2jw8/audiobook_player_m4b_supported/), [best M4B player](https://www.reddit.com/r/androidapps/comments/932q6b/best_app_to_play_m4b_files_audiobooks/) | Preserve existing native/synthesized chapter behavior and add corpus tests later |
| Cross-device sync integrity | Strong, 5+ threads | [Multi-device player](https://www.reddit.com/r/androidapps/comments/ap43qt/looking_for_a_good_audiobook_player_with_sync/), [cloud player warning](https://www.reddit.com/r/audible/comments/11df3fj/warning_do_not_use_the_cloud_player_if_youre/) | Deferred until a privacy-preserving server contract exists |
| Library organization/search | Moderate/strong, 4+ threads | [Folders/categories](https://www.reddit.com/r/audiobooks/comments/p4xkxk/audiobook_app_with_folders_categories_options/), [best app](https://www.reddit.com/r/audiobooks/comments/1gof5m1/best_app_for_audiobooks/), [cloud player](https://www.reddit.com/r/androidapps/comments/1gkdw5z/cloud_audiobook_player/) | Add persistent completion filtering and private search history |
| Trustworthy sleep timer | Moderate recurring | [Sleep timer use](https://www.reddit.com/r/audible/comments/1sq8x3q/does_anyone_else_use_the_sleep_timer/) plus progress-loss threads | Expose remaining state and a one-action extension without resetting context |
| One-step debrid acquisition | Strong in niche, 8+ threads | [RD audiobook streaming](https://www.reddit.com/r/RealDebrid/comments/1n4shv8/audiobook_streaming_functionality_with_realdebrid/), [ABS + RD](https://www.reddit.com/r/audiobookshelf/comments/1qiewpn/any_kind_of_implementation_of_real_debrid_and/), [Stremio-like audiobooks](https://www.reddit.com/r/Piracy/comments/1b59z32/audiobook_streaming_similar_to/), [RD books question](https://www.reddit.com/r/RealDebrid/comments/19erfg7/question_about_rd_ebooksaudio_books/) | Preserve explicit provider stages and authorized-account boundaries; scraper work is not this release’s focus |

Additional recurring themes included self-hosted remote access and accessibility/remote controls. Captions/transcripts appeared in fewer independent results and are treated as an emerging need rather than a universal priority.

### Selected features influenced by Reddit

1. **Configurable rewind/forward intervals.** Driving-control needs appeared in at least six independent discussions. Current behavior is fixed at ten seconds. Acceptance therefore requires separate, persistent intervals, dynamic spoken labels, boundary-safe real player seeks, and consistency in the full player.
2. **Sleep-timer extension.** Trustworthy sleep timers and progress recovery recur across timer and progress discussions. Current behavior requires replacing the timer. Acceptance therefore requires one-action extension of an active duration timer, accurate remaining-time state, and no accidental conversion of end-of-chapter mode.
3. **Missing-file detection and repair.** Offline/storage issues appeared in at least seven threads and recur heavily in Voice’s scoped-storage issue cluster. Current scanning trusts Room’s `DOWNLOADED` state. Acceptance therefore requires detecting partial multipart loss, retaining metadata/progress, explicit confirmation, and clearing only stale file state without deleting anything.
4. **Persistent completion filtering.** Organization needs recur across folders/categories and app-selection discussions. Acceptance requires All/In progress/Finished states, a visible count/empty state, and restart persistence.

### Rejected or deferred Reddit suggestions

- Cross-device sync: high value but requires an account/server/conflict architecture outside this local-first release.
- Captions/transcripts: valuable accessibility feature, but lawful transcript availability and synchronization require a larger format/data design.
- Provider-specific extraction from paid services: inappropriate and potentially conflicts with DRM, authentication, payment, and provider restrictions.
- Tasker auto-play of one title: isolated preference, lower value than core player controls.
- Scraper ranking/result redesign: acquisition already works and scraper work does not count toward this goal.

## Other evidence

- [Android Media3](https://developer.android.com/media/media3): Player/ExoPlayer, MediaSession, MediaSessionService, MediaLibraryService, and external control architecture.
- [Android media apps for cars](https://developer.android.com/training/cars/media): browsable/playable hierarchy, voice/system UI, and distraction safeguards.
- [Android accessibility](https://developer.android.com/guide/topics/ui/accessibility/apps): labeled controls, scalable content, adequate targets, and full-flow testing.
- [Spotify audiobook help](https://support.spotify.com/us/article/audiobooks/): catalog browse, samples/metadata, save, speed, ±15-second skips, sleep timer, sharing, ratings, and whole-book offline behavior.
- [Audiobookshelf](https://github.com/advplyr/audiobookshelf): per-user progress, downloads/streaming, metadata, collections, and server ecosystem.
- [Voice](https://github.com/PaulWoitaschek/Voice): local folders, formats, chapters, timer/fade, speed, automatic rewind, bookmarks, and recurring ingestion/control issues.
- [Smart AudioBook Player](https://play.google.com/store/apps/details?id=ak.alizandro.smartaudiobookplayer): library states, bookmarks, playback history, Chromecast, and audiobook controls.
- [Libation](https://github.com/rmcrackan/Libation): portability, wishlist, localization, and accessibility issue evidence.

## Selected release

| Feature | Area | Why selected | Persistence | New workflow/screen addition |
| --- | --- | --- | --- | --- |
| Home activity overview | Home | Core return loop using real Room/download state | Derived durable data | Substantial Home addition |
| Finished/in-progress filter | Library organization | Existing state becomes a useful user capability | Local preference | Persistent filter workflow |
| Configurable rewind/forward | Playback | Frequent audiobook and driving need | Local preference | Settings + real player controls |
| Extend active sleep timer | Playback | Removes repeated timer reconstruction | Active playback state | Real player workflow |
| Missing-file repair | Storage/offline | Repairs stale state without deleting metadata | Room correction | Storage scan/confirmation workflow |
| Search history/suggestions | Search/discovery | Faster repeated local-library lookup with privacy control | Local preference | Persistent search workflow |

This set spans Home, Library, Playback, Storage/Offline, and Search. Five features add persistent or substantial workflows; at least four persist or derive from durable data. Four are directly informed by recurring Reddit themes.
