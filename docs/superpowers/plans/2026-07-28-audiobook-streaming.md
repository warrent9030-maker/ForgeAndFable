# Audiobook Streaming Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Implement first-class audiobook streaming with a stream-first global default, per-book override, ranked best-match playback, and explicit alternate-source Stream/Download actions.

**Architecture:** A pure delivery-preference policy and delivery planner determine local versus remote behavior. An injected stream resolver converts one exact source into validated direct/provider-backed playable URLs, while an `AudiobookPlaybackCoordinator` centralizes playback for detail, library, and car entry points. `ForgePlayerManager` continues to own Media3 playback and adds a bounded, position-preserving refresh hook for expired remote URLs.

**Tech Stack:** Kotlin, coroutines/Flow, Jetpack Compose Material 3, Room 23→24, Hilt, Media3/ExoPlayer, Retrofit/OkHttp, kotlinx.serialization, JUnit/MockK, Gradle/JDK 17.

## Global Constraints

- New and migrated installations default to `STREAM_FIRST`.
- A stream failure must never silently start a download.
- `SourceRecommendationPolicy` remains the authority for ranked best-match ordering.
- An explicitly selected alternate must remain exact and must not be replaced by a recommendation.
- Provider tokens and signed URL query strings must not be persisted in playback descriptors or emitted in logs/errors.
- Stream URL refresh is attempted at most once per playback attempt and preserves book-wide position.
- Existing mobile-data download policy and provider download orchestration remain unchanged.
- Use JDK 17 for every Gradle command.
- Preserve all unrelated working-tree changes; inspect each target file before editing and make narrow edits.
- Do not commit unless the user explicitly authorizes commits.

## File Structure

### New production files

- `app/src/main/java/com/forgeandfable/domain/player/AudiobookDeliveryPreference.kt` — persisted preference values and safe decoding.
- `app/src/main/java/com/forgeandfable/domain/player/AudiobookDeliveryPreferenceResolver.kt` — global/per-book resolution.
- `app/src/main/java/com/forgeandfable/domain/player/AudiobookDeliveryPlan.kt` — pure local/remote/download-required planning.
- `app/src/main/java/com/forgeandfable/domain/player/AudiobookStreamResolver.kt` — resolver interface, typed results, refresh identity.
- `app/src/main/java/com/forgeandfable/domain/player/DefaultAudiobookStreamResolver.kt` — direct, TorBox, Real-Debrid, and multipart resolution.
- `app/src/main/java/com/forgeandfable/domain/player/AudiobookPlaybackCoordinator.kt` — shared detail/library/car orchestration and bounded refresh.
- `app/src/main/java/com/forgeandfable/domain/player/StreamPlaybackErrorPolicy.kt` — pure Media3 error classification and one-retry gate.

### New tests

- `app/src/test/java/com/forgeandfable/domain/player/AudiobookDeliveryPreferenceResolverTest.kt`
- `app/src/test/java/com/forgeandfable/domain/player/AudiobookDeliveryPlanTest.kt`
- `app/src/test/java/com/forgeandfable/domain/player/DefaultAudiobookStreamResolverTest.kt`
- `app/src/test/java/com/forgeandfable/domain/player/AudiobookPlaybackCoordinatorTest.kt`
- `app/src/test/java/com/forgeandfable/domain/player/StreamPlaybackErrorPolicyTest.kt`
- `app/src/test/java/com/forgeandfable/ui/screens/detail/AudiobookSourceActionPolicyTest.kt`

### Existing files modified

- Room/entities/schema: `UserSettingsEntity.kt`, `LibraryItemEntity.kt`, `LibraryItemDao.kt`, `AppDatabase.kt`, `AppModule.kt`, `AppDatabaseMigrationTest.kt`, generated `24.json`.
- Backup: `BackupDto.kt`, `BackupExportUseCase.kt`, `BackupImportUseCase.kt`, `BackupDtoSerializationTest.kt`.
- Player: `PlaybackDescriptorStore.kt`, `ForgePlayerManager.kt`, and focused player tests.
- Settings: `SettingsViewModel.kt`, `SettingsScreen.kt`.
- Detail: `BookDetailViewModel.kt`, `BookDetailScreen.kt`, recommendation/action tests.
- Library/car: `LibraryViewModel.kt`, `CarMediaSessionCallback.kt`, their focused tests.

---

### Task 1: Delivery Preference and Pure Planning

**Files:**
- Create: `app/src/main/java/com/forgeandfable/domain/player/AudiobookDeliveryPreference.kt`
- Create: `app/src/main/java/com/forgeandfable/domain/player/AudiobookDeliveryPreferenceResolver.kt`
- Create: `app/src/main/java/com/forgeandfable/domain/player/AudiobookDeliveryPlan.kt`
- Test: `app/src/test/java/com/forgeandfable/domain/player/AudiobookDeliveryPreferenceResolverTest.kt`
- Test: `app/src/test/java/com/forgeandfable/domain/player/AudiobookDeliveryPlanTest.kt`

**Interfaces:**
- Produces: `AudiobookDeliveryPreference`, `AudiobookDeliveryPreference.fromStorage(String?)`, `AudiobookDeliveryPreferenceResolver.resolve(global, override)`, `AudiobookDeliveryPlanner.plan(...)`, and `AudiobookDeliveryPlan`.
- Consumes: no provider or Android APIs; this slice is pure Kotlin.

- [ ] **Step 1: Write failing preference tests**

Cover stream-first default, unknown values, null per-book inheritance, and both override directions:

```kotlin
@Test fun `unknown stored preference safely defaults to stream first`() {
    assertEquals(STREAM_FIRST, AudiobookDeliveryPreference.fromStorage("future-value"))
}

@Test fun `book override wins over global preference`() {
    assertEquals(
        STREAM_FIRST,
        AudiobookDeliveryPreferenceResolver.resolve(DOWNLOAD_FIRST, STREAM_FIRST),
    )
}
```

- [ ] **Step 2: Run the preference test and confirm it fails**

Run:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*AudiobookDeliveryPreferenceResolverTest'
```

Expected: compilation fails because the preference types do not exist.

- [ ] **Step 3: Implement safe preference decoding and effective resolution**

Use stable storage strings rather than Room enum ordinal conversion:

```kotlin
enum class AudiobookDeliveryPreference(val storageValue: String) {
    STREAM_FIRST("STREAM_FIRST"),
    DOWNLOAD_FIRST("DOWNLOAD_FIRST");

    companion object {
        fun fromStorage(value: String?): AudiobookDeliveryPreference =
            entries.firstOrNull { it.storageValue == value } ?: STREAM_FIRST
    }
}

object AudiobookDeliveryPreferenceResolver {
    fun resolve(
        global: AudiobookDeliveryPreference,
        override: AudiobookDeliveryPreference?,
    ): AudiobookDeliveryPreference = override ?: global
}
```

- [ ] **Step 4: Write failing delivery-plan tests**

Test these exact states: stream remote; stream local fallback when no remote identity; download-first valid local; download-first without local returns `DownloadRequired`; explicit stream failure never returns `DownloadRequired`; multipart local URLs retain order and aligned durations.

- [ ] **Step 5: Implement the pure plan model**

Define sealed results with no Android dependencies:

```kotlin
sealed interface AudiobookDeliveryPlan {
    data class Stream(val source: LibraryItemEntity) : AudiobookDeliveryPlan
    data class PlayLocal(
        val urls: List<String>,
        val partDurationsMs: List<Long>,
    ) : AudiobookDeliveryPlan
    data class DownloadRequired(val source: LibraryItemEntity) : AudiobookDeliveryPlan
    data object Unavailable : AudiobookDeliveryPlan
}
```

`AudiobookDeliveryPlanner.plan` must use a shared local-media extractor and only return `PlayLocal` for existing/usable local paths. For `STREAM_FIRST`, choose `Stream` when durable remote/provider identity exists, otherwise local fallback. For `DOWNLOAD_FIRST`, choose local media, otherwise `DownloadRequired`.

- [ ] **Step 6: Run both focused tests**

Run:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*AudiobookDeliveryPreferenceResolverTest' --tests '*AudiobookDeliveryPlanTest'
```

Expected: PASS.

- [ ] **Step 7: Review checkpoint**

Inspect `git diff` only for Task 1 files. Confirm no provider logic, file writes, or automatic download invocation entered the pure policy.

---

### Task 2: Persist Global and Per-Book Preferences

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/local/entity/UserSettingsEntity.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/local/entity/LibraryItemEntity.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/local/dao/LibraryItemDao.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/repository/LibraryRepository.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/local/AppDatabase.kt`
- Modify: `app/src/main/java/com/forgeandfable/di/AppModule.kt`
- Modify: `app/src/test/java/com/forgeandfable/data/local/AppDatabaseMigrationTest.kt`
- Generate: `app/schemas/com.forgeandfable.data.local.AppDatabase/24.json`

**Interfaces:**
- Consumes: Task 1 storage values.
- Produces: `UserSettingsEntity.audiobookDeliveryPreference: String`, `LibraryItemEntity.audiobookDeliveryOverride: String?`, and `LibraryRepository.updateAudiobookDeliveryOverride(itemId, value)`.

- [ ] **Step 1: Add a failing migration test**

Assert migration 23→24 executes exactly:

```sql
ALTER TABLE user_settings ADD COLUMN audiobookDeliveryPreference TEXT NOT NULL DEFAULT 'STREAM_FIRST'
ALTER TABLE library_items ADD COLUMN audiobookDeliveryOverride TEXT DEFAULT NULL
```

Also assert `MIGRATION_23_24.startVersion == 23` and `endVersion == 24`.

- [ ] **Step 2: Run the migration test and confirm it fails**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*AppDatabaseMigrationTest*23*24*'
```

Expected: failure because migration 23→24 is absent.

- [ ] **Step 3: Add entity fields and migration**

Add defaulted named fields:

```kotlin
val audiobookDeliveryPreference: String = AudiobookDeliveryPreference.STREAM_FIRST.storageValue
```

and:

```kotlin
val audiobookDeliveryOverride: String? = null
```

Bump both Room `version` and `AppDatabase.VERSION` to 24, define `MIGRATION_23_24`, and register it in `AppModule`.

- [ ] **Step 4: Add a narrow DAO/repository update**

Avoid overwriting a concurrently refreshed item:

```kotlin
@Query("UPDATE library_items SET audiobookDeliveryOverride = :value WHERE id = :itemId")
suspend fun updateAudiobookDeliveryOverride(itemId: Long, value: String?)
```

Expose the same method from `LibraryRepository`.

- [ ] **Step 5: Run migration tests and Room compilation**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*AppDatabaseMigrationTest' kspDebugKotlin
```

Expected: PASS and generated schema `24.json` exists.

- [ ] **Step 6: Inspect schema defaults**

Verify `24.json` declares the settings field non-null with `'STREAM_FIRST'` and the item override nullable. Confirm no accidental schema edits to unrelated columns.

---

### Task 3: Backup Compatibility

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/backup/BackupDto.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/backup/BackupExportUseCase.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/backup/BackupImportUseCase.kt`
- Modify: `app/src/test/java/com/forgeandfable/data/backup/BackupDtoSerializationTest.kt`

**Interfaces:**
- Consumes: entity storage strings from Task 2.
- Produces: backward-compatible JSON fields `audiobookDeliveryPreference` and `audiobookDeliveryOverride`.

- [ ] **Step 1: Write failing old/new backup tests**

Add one old JSON fixture with neither field and assert it decodes to stream-first/null. Add a round-trip fixture with global download-first and a book stream-first override.

```kotlin
assertEquals("STREAM_FIRST", decoded.settings?.audiobookDeliveryPreference)
assertNull(decoded.libraryItems.single().audiobookDeliveryOverride)
```

- [ ] **Step 2: Run focused backup tests and confirm failure**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*BackupDtoSerializationTest'
```

- [ ] **Step 3: Add DTO defaults and mappings**

Use serialized defaults:

```kotlin
val audiobookDeliveryPreference: String = "STREAM_FIRST"
val audiobookDeliveryOverride: String? = null
```

Map both directions. On import, normalize global values through `AudiobookDeliveryPreference.fromStorage(...).storageValue`; normalize nullable overrides to null unless recognized.

- [ ] **Step 4: Run backup tests**

Run the focused test plus existing backup import/export tests. Expected: PASS, including old JSON.

---

### Task 4: Resolve Direct and Provider-Backed Streams

**Files:**
- Create: `app/src/main/java/com/forgeandfable/domain/player/AudiobookStreamResolver.kt`
- Create: `app/src/main/java/com/forgeandfable/domain/player/DefaultAudiobookStreamResolver.kt`
- Modify: `app/src/main/java/com/forgeandfable/di/AppModule.kt`
- Test: `app/src/test/java/com/forgeandfable/domain/player/DefaultAudiobookStreamResolverTest.kt`

**Interfaces:**
- Produces:

```kotlin
interface AudiobookStreamResolver {
    suspend fun resolve(source: LibraryItemEntity): AudiobookStreamResult
    suspend fun refresh(descriptor: StreamRefreshDescriptor): AudiobookStreamResult
}

sealed interface AudiobookStreamResult {
    data class Playable(
        val urls: List<String>,
        val stablePartIds: List<String>,
        val partDurationsMs: List<Long>,
        val refreshDescriptor: StreamRefreshDescriptor?,
    ) : AudiobookStreamResult
    data class ProviderUnavailable(val provider: String) : AudiobookStreamResult
    data object UnsupportedSource : AudiobookStreamResult
    data object NoPlayableAudio : AudiobookStreamResult
    data class ResolutionFailed(val userMessage: String) : AudiobookStreamResult
}
```

- Consumes: `TokenProvider`, `TorBoxRepository.resolveDownloadUrl`, `RealDebridRepository.resolveDownloadUrl`/grouped resolution, durable source identities.

- [ ] **Step 1: Write resolver contract tests using fakes**

Cover exact direct audio HTTPS acceptance; magnet and HTML/page URL rejection; missing TorBox/RD token; one-part TorBox and RD resolution; ordered multipart resolution; incomplete multipart failure; sanitized provider exception.

- [ ] **Step 2: Run tests and confirm the resolver is missing**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*DefaultAudiobookStreamResolverTest'
```

- [ ] **Step 3: Implement typed identities and direct URL policy**

`StreamRefreshDescriptor` must contain only source type and durable item/file IDs; it must not contain provider tokens or signed URLs. Direct URL eligibility must require HTTP(S) plus a known audiobook extension or provider media metadata. Reject magnets and generic web pages before calling Media3.

- [ ] **Step 4: Implement TorBox and Real-Debrid branches**

Resolve the exact source/file identities through existing repository methods. Keep multipart URLs, stable IDs, and durations index-aligned. If any required part fails, return one typed failure rather than a partial playlist.

- [ ] **Step 5: Bind the implementation in Hilt**

Provide `AudiobookStreamResolver` as a singleton without changing existing repository bindings.

- [ ] **Step 6: Run resolver tests and compile**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*DefaultAudiobookStreamResolverTest' compileDebugKotlin
```

Expected: PASS.

---

### Task 5: Central Playback Coordinator and Exact Candidate Selection

**Files:**
- Create: `app/src/main/java/com/forgeandfable/domain/player/AudiobookPlaybackCoordinator.kt`
- Modify: `app/src/main/java/com/forgeandfable/di/AppModule.kt`
- Test: `app/src/test/java/com/forgeandfable/domain/player/AudiobookPlaybackCoordinatorTest.kt`
- Modify: `app/src/test/java/com/forgeandfable/ui/screens/detail/SourceRecommendationPolicyTest.kt`

**Interfaces:**
- Consumes: Tasks 1 and 4, `UserSettingsDao`, `LibraryRepository`, `ForgePlayerManager`, `SourceRecommendationPolicy` result supplied by detail.
- Produces:

```kotlin
suspend fun playDefault(
    item: LibraryItemEntity,
    rankedCandidates: List<LibraryItemEntity> = emptyList(),
): AudiobookPlaybackResult

suspend fun playExact(source: LibraryItemEntity): AudiobookPlaybackResult
```

- [ ] **Step 1: Write coordinator tests**

Prove: global setting is read safely; per-book override wins; ranked candidates are attempted in ranking order for stream eligibility; explicit alternate calls resolver exactly once for that exact ID; stream failure does not invoke download APIs; local playback passes aligned parts/progress to `ForgePlayerManager`.

- [ ] **Step 2: Run the coordinator test and confirm failure**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*AudiobookPlaybackCoordinatorTest'
```

- [ ] **Step 3: Implement coordinator result types and orchestration**

Use typed results:

```kotlin
sealed interface AudiobookPlaybackResult {
    data object Started : AudiobookPlaybackResult
    data class DownloadRequired(val source: LibraryItemEntity) : AudiobookPlaybackResult
    data class Failed(val reason: AudiobookStreamResult) : AudiobookPlaybackResult
}
```

Do not inject or call `AppStorageDownloader`. `playExact` must bypass recommendation. `playDefault` receives already-ranked candidates from the detail layer and selects the first operation-eligible candidate without changing trust scores.

- [ ] **Step 4: Bind coordinator and run tests**

Run coordinator, source recommendation, delivery-plan, and resolver tests. Expected: PASS.

---

### Task 6: Safe Playback Descriptor and One-Shot URL Refresh

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/domain/player/PlaybackDescriptorStore.kt`
- Modify: `app/src/main/java/com/forgeandfable/domain/player/ForgePlayerManager.kt`
- Create: `app/src/main/java/com/forgeandfable/domain/player/StreamPlaybackErrorPolicy.kt`
- Test: `app/src/test/java/com/forgeandfable/domain/player/StreamPlaybackErrorPolicyTest.kt`
- Add/modify: focused descriptor/player tests under `app/src/test/java/com/forgeandfable/domain/player/`

**Interfaces:**
- Consumes: `StreamRefreshDescriptor` and resolver refresh from Task 4.
- Produces: a player error callback registered by the coordinator and a descriptor that stores durable identity instead of using signed URLs as restoration authority.

- [ ] **Step 1: Write failing error-policy tests**

Test HTTP 401/403/404-expired provider responses trigger a refresh only when a refresh descriptor exists; generic I/O, decoder errors, and a second failure do not. Use the exact Media3 exception types available in the project dependency version.

- [ ] **Step 2: Write descriptor compatibility/privacy tests**

Decode an old descriptor without refresh identity. Encode a new remote descriptor and assert no token and no signed query parameter appears in serialized JSON.

- [ ] **Step 3: Implement pure error classification**

`StreamPlaybackErrorPolicy.shouldRefresh(error, hasDescriptor, alreadyRetried)` returns false after one retry and for non-expiry failures.

- [ ] **Step 4: Add bounded refresh handling**

Add a narrow player-to-coordinator error callback. Before reload, capture book-wide position. Resolve once, reload URLs, and seek to the captured position. Reset the retry gate only on a new explicit playback request, not on player buffering transitions.

- [ ] **Step 5: Update descriptor restoration**

Local descriptors may continue to restore local URLs. Remote descriptors use durable refresh identity; stale signed URLs are not the durable authority. Old descriptors decode safely and either restore usable local playback or fail cleanly.

- [ ] **Step 6: Run player-focused tests**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest --tests '*StreamPlaybackErrorPolicyTest' --tests '*PlaybackDescriptor*' --tests '*AutoPlaybackResolverTest'
```

Expected: PASS.

---

### Task 7: Settings UI for App Default

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/settings/SettingsViewModel.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/settings/SettingsScreen.kt`
- Add: `app/src/test/java/com/forgeandfable/ui/screens/settings/AudiobookDeliverySettingsTest.kt`

**Interfaces:**
- Consumes: Task 2 settings field and Task 1 safe decoder.
- Produces: `SettingsUiState.audiobookDeliveryPreference` and `updateAudiobookDeliveryPreference(...)`.

- [ ] **Step 1: Read the dirty ViewModel and preserve existing edits**

Before editing, inspect the complete current diff for `SettingsViewModel.kt`; do not restore or rewrite unrelated changes.

- [ ] **Step 2: Write a failing settings mapping test**

Test entity→UI defaults unknown values to stream-first and save UI→entity persists `DOWNLOAD_FIRST`.

- [ ] **Step 3: Add state, initialization, update, and save mapping**

Use `AudiobookDeliveryPreference` in UI state and save `storageValue` into Room.

- [ ] **Step 4: Add the selector to Settings**

Under Playback or Downloads, add **Audiobook default action** with exactly two options: **Stream first** and **Download/local first**. Follow existing Material 3 row/dialog patterns and accessibility semantics.

- [ ] **Step 5: Run settings tests and compile**

Run the new settings test, existing provider selection tests, and `compileDebugKotlin`. Expected: PASS.

---

### Task 8: Book Detail Default, Override, and Alternate Actions

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/detail/BookDetailViewModel.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/detail/BookDetailScreen.kt`
- Create: `app/src/test/java/com/forgeandfable/ui/screens/detail/AudiobookSourceActionPolicyTest.kt`
- Modify/add: focused `BookDetailViewModel` tests if an existing harness is available.

**Interfaces:**
- Consumes: coordinator, preference resolver, recommendation policy, narrow repository override update.
- Produces: effective preference/override UI state, resolving source ID, failed source/action state, `streamRecommended()`, `streamSource(source)`, `downloadSource(source)`, `setDeliveryOverride(value)`.

- [ ] **Step 1: Write failing source-action policy tests**

Test primary stream-first uses the ranked recommendation; download-first preserves local/download path; exact alternate remains exact; Stream and Download enabled states are independent; failure actions include Retry Stream, Download this source, and Choose another version.

- [ ] **Step 2: Add ViewModel state and methods**

Track `streamResolvingSourceId`, last failed exact source, typed error message, global preference, and nullable override. Persist override through the narrow repository method. Route Download exclusively to existing `addSource`.

- [ ] **Step 3: Replace detail-only local URL selection**

Remove or stop using the duplicated private `playbackUrls` helper. Route default and exact remote playback through the coordinator. Preserve existing progress, chapter, and player controls.

- [ ] **Step 4: Update recommended and alternate cards**

Give both card types explicit **Stream** and **Download** buttons when eligible. Keep “Choose another version” disclosure. Disable only duplicate actions for the resolving source and retain list state during failure.

- [ ] **Step 5: Add per-book selector and actionable failure UI**

Choices are exactly **Use app default**, **Stream first**, and **Download/local first**. A failed stream must expose Retry Stream, Download this source, and alternate disclosure without auto-invoking download.

- [ ] **Step 6: Run detail tests**

Run new action-policy tests plus `SourceRecommendationPolicyTest`, `DownloadSourcePolicyTest`, `SourceResultDeduperTest`, and `SourceTrustMapperTest`. Expected: PASS.

---

### Task 9: Library and Car Playback Consistency

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/home/LibraryViewModel.kt`
- Modify: `app/src/main/java/com/forgeandfable/domain/player/CarMediaSessionCallback.kt`
- Modify/add: focused tests under `ui/screens/home/` and `domain/player/`.

**Interfaces:**
- Consumes: coordinator from Task 5.
- Produces: all three playback surfaces use one delivery policy.

- [ ] **Step 1: Inspect and preserve current dirty changes**

Read the current diffs for both files. Integrate around existing changes rather than replacing either file wholesale.

- [ ] **Step 2: Write failing library/car behavior tests**

Library test: stream-first remote identity resolves remotely; missing remote falls back to existing local; unavailable reports failure. Car test: uses coordinator/default plan and returns an empty/error result when no playback path exists instead of constructing an invalid MediaItem.

- [ ] **Step 3: Replace LibraryViewModel URL precedence**

Route `playItem` through coordinator and remove/stop using its private local/remote `playbackUrls` helper. Preserve `nowPlayingId`, snackbar behavior, and player state observation.

- [ ] **Step 4: Replace car URL precedence**

Use coordinator-compatible preparation for `onSetMediaItems`/`onAddMediaItems`. Because callback methods return MediaItems, add a coordinator preparation API if needed rather than blocking or launching untracked work. Preserve browsing metadata and MediaSession contracts.

- [ ] **Step 5: Run focused tests and compile**

Run library/car tests plus player tests and `compileDebugKotlin`. Expected: PASS.

---

### Task 10: Controlled HTTP Integration and UI Regression Verification

**Files:**
- Add/modify: player integration tests under `app/src/test/java/com/forgeandfable/domain/player/` using MockWebServer if already available.
- Modify: Gradle test dependency only if MockWebServer is not already present and adding it is necessary.

**Interfaces:**
- Consumes: completed resolver/coordinator/player stack.
- Produces: evidence that HTTP single/multipart streams and one-shot refresh work end-to-end at the non-UI layer.

- [ ] **Step 1: Add a controlled single-file HTTP test**

Serve a small valid audio fixture or deterministic Media3-compatible response and assert the resolver/coordinator supplies the URL and player reaches prepared/playing state without writing app storage.

- [ ] **Step 2: Add multipart ordering and position test**

Serve two parts, assert playlist order, stable IDs, aligned durations, and book-wide resume mapping through `AutoPlaybackResolver`.

- [ ] **Step 3: Add expired URL refresh test**

First endpoint returns an expiry/auth response; refreshed endpoint succeeds. Assert exactly one provider re-resolution and restored book-wide position. Add a second-failure case proving no loop.

- [ ] **Step 4: Run integration and focused regression tests**

Run all new streaming tests plus existing player, source recommendation, download policy, migration, and backup tests. Expected: PASS.

---

### Task 11: Completion Audit, Android Verification, and Debug Build

**Files:**
- Review all changed files.
- Update generated Room schema only; update project status documentation only if existing conventions require it.

**Interfaces:**
- Produces: requirement-to-evidence audit and build/test results.

- [ ] **Step 1: Build the prompt-to-artifact checklist**

Map each acceptance criterion to concrete evidence:

1. stream-first fresh/migrated default → entity default + migration test;
2. configurable app default → settings UI/state/persistence test;
3. per-book override → entity/DAO/detail UI test;
4. ranked best match → recommendation/coordinator test;
5. alternate exact source → detail/coordinator exactness test;
6. direct/provider/multipart playback → resolver/integration tests;
7. one refresh preserving position → player integration test;
8. no silent download → coordinator/detail test;
9. detail/library/car consistency → three entry-point tests;
10. migration/backup/build → command output and schema diff.

Do not treat a green aggregate test as evidence unless its included tests cover each row.

- [ ] **Step 2: Inspect changed-file scope and privacy**

Run `git diff --check`, review all streaming diffs, search for token logging and persisted signed URLs, and confirm unrelated dirty files were not altered by this feature.

- [ ] **Step 3: Run complete unit tests**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew testDebugUnitTest
```

Expected: BUILD SUCCESSFUL with zero failed tests.

- [ ] **Step 4: Run lint and compile gates**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew lintDebug compileDebugKotlin
```

Expected: BUILD SUCCESSFUL. Report any existing baseline lint failure separately with exact output; do not call the feature complete while a relevant failure remains.

- [ ] **Step 5: Run migration tests on an emulator/device**

Use the Android emulator skill, build/install if needed, and run the migration instrumentation target. If no emulator/device is available, explicitly report this acceptance gate as unverified rather than substituting unit tests.

- [ ] **Step 6: Determine a valid version code**

```bash
gh release list --repo warrent9030-maker/ForgeAndFable --limit 5
```

Choose a version code greater than the latest release run number.

- [ ] **Step 7: Build the debug APK**

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ./gradlew assembleDebug -PversionCode=<verified-next-number>
```

Expected artifact: `app/build/outputs/apk/debug/app-debug.apk` and BUILD SUCCESSFUL.

- [ ] **Step 8: Perform emulator smoke testing**

Verify Settings selector, per-book selector, ranked recommended Stream action, exact alternate Stream action, explicit Download action, local fallback, and visible stream failure behavior. Capture screenshots/log evidence where practical.

- [ ] **Step 9: Final completion audit**

Revisit every checklist row with file paths, test names, command outputs, and observed UI behavior. Identify any missing or weakly verified requirement and continue work until it has direct evidence. Do not claim completion based only on implementation effort or aggregate green status.
