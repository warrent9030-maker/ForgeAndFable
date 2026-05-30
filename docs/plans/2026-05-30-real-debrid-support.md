# Real-Debrid Support Implementation Plan

> **For Hermes:** Use `forgeandfable-codex` and `subagent-driven-development` to implement this plan task-by-task. Route all Kotlin/Android edits through Codex CLI.

**Goal:** Add Real-Debrid as a second debrid provider for Forge & Fable so users can save a Real-Debrid API token, test it, add magnet-based audiobook/book sources to Real-Debrid, resolve downloadable links, download them into app storage, and optionally import existing Real-Debrid torrents from a Library-side inbox.

**Architecture:** Do this in layers instead of sprinkling `if TorBox else Real-Debrid` through the app. Keep existing TorBox behavior stable, add Real-Debrid API/repository/model support, then introduce a small provider-routing layer for source actions and downloads. Avoid migrating existing TorBox identity columns unless a task explicitly proves it is safe; Real-Debrid can use additive columns/identity helpers first.

**Tech Stack:** Kotlin, Android Compose, Hilt, Retrofit, OkHttp, kotlinx.serialization, Room, coroutines, existing `AppStorageDownloader`.

---

## Scope / Acceptance Criteria

### Must work in the first complete implementation

- Settings has a Real-Debrid section with:
  - enabled toggle
  - API token/password field
  - Test connection button
  - inline success/failure message
- Real-Debrid token is stored encrypted-at-rest separately from the TorBox token.
- TorBox token behavior remains unchanged.
- Magnet source rows can show `Add to Real-Debrid` when Real-Debrid is enabled and TorBox is not selected/available for that action.
- Adding a magnet to Real-Debrid calls:
  - `POST /rest/1.0/torrents/addMagnet`
  - `GET /rest/1.0/torrents/info/{id}`
  - `POST /rest/1.0/torrents/selectFiles/{id}` when needed
  - then downloads a selected Real-Debrid link through app storage.
- Real-Debrid direct/unrestricted links use:
  - `POST /rest/1.0/unrestrict/link`
- Library rows record enough Real-Debrid identity to retry/resume downloads without creating duplicate `CUSTOM_SCRAPER` rows.
- Real-Debrid remote items can optionally appear in a Library-side inbox, separate from the actual library grid, matching the TorBox inbox pattern.
- Unit tests cover auth, models, repository flow, source labels, and no-regression TorBox behavior.

### Explicit non-goals for this pass

- No paid-account purchase/plan management.
- No OAuth device flow unless personal API tokens prove unusable. Start with Bearer API token because it matches Real-Debrid's documented REST API usage.
- No broad UI redesign of Library/Discover.
- No attempt to support every Real-Debrid hoster feature. Implement the paths Forge & Fable needs: auth, magnet torrents, torrent info/select, unrestrict link, download.

---

## Real-Debrid API Notes

Base URL: `https://api.real-debrid.com/rest/1.0/`

Auth header:

```http
Authorization: Bearer <REAL_DEBRID_API_TOKEN>
```

Endpoints to model:

- `GET user` — lightweight token test.
- `GET torrents` — user's torrent list, used for optional inbox and matching existing torrents.
- `GET torrents/info/{id}` — torrent details including files/links/status.
- `GET torrents/instantAvailability/{hash}` — cache check by info hash.
- `POST torrents/addMagnet` with form field `magnet` — add magnet.
- `POST torrents/selectFiles/{id}` with form field `files` — start selected files. Usually comma-separated file IDs or `all`.
- `POST unrestrict/link` with form field `link` — convert RD link/hoster link into direct download URL.
- `DELETE torrents/delete/{id}` — optional cleanup only; do not expose/delete by default.

Implementation detail: Real-Debrid returns HTTP status codes as meaningful errors. Preserve response body snippets in thrown messages like `TorBoxRepository` does.

---

## Phase 1 — Token storage and settings

### Task 1: Add provider-aware token storage tests

**Objective:** Prove TorBox and Real-Debrid tokens are stored separately.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/remote/auth/TokenInterceptor.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/remote/auth/EncryptedTokenProvider.kt`
- Test: `app/src/test/java/com/forgeandfable/data/remote/auth/TokenInterceptorTest.kt`
- Create test if needed: `app/src/test/java/com/forgeandfable/data/remote/auth/DebridTokenProviderTest.kt`

**Implementation guidance:**

Add a provider enum and provider-aware interface without breaking existing TorBox call sites immediately:

```kotlin
enum class DebridProviderKey { TORBOX, REAL_DEBRID }

interface DebridTokenProvider {
    suspend fun getToken(provider: DebridProviderKey): String?
    suspend fun saveToken(provider: DebridProviderKey, token: String)
    suspend fun clearToken(provider: DebridProviderKey)
}
```

Keep the current `TokenProvider` interface as a TorBox compatibility wrapper during the transition, or update call sites in the same Codex task if compilation is simpler.

**Tests to add:**

- Saving Real-Debrid token does not change TorBox token.
- Clearing Real-Debrid token does not clear TorBox token.
- `TokenInterceptor` still preserves an explicit `Authorization` header.

**Verification:**

Run focused tests:

```bash
ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_ROOT=$PWD/.android-sdk GRADLE_USER_HOME=$PWD/.gradle-home ./gradlew testDebugUnitTest --tests '*Token*' --no-daemon
```

Expected: token/interceptor tests pass.

---

### Task 2: Add Real-Debrid settings state and persistence flag

**Objective:** Persist Real-Debrid enabled state separately from TorBox enabled state.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/local/entity/UserSettingsEntity.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/local/AppDatabase.kt`
- Modify: `app/src/main/java/com/forgeandfable/di/AppModule.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/settings/SettingsViewModel.kt`
- Test if existing DB tests exist; otherwise add focused unit tests around ViewModel state.

**Implementation guidance:**

Add:

```kotlin
@ColumnInfo(name = "real_debrid_enabled")
val realDebridEnabled: Boolean = false
```

Bump Room database version from `6` to `7` and add `MIGRATION_6_7`:

```kotlin
db.execSQL("ALTER TABLE user_settings ADD COLUMN real_debrid_enabled INTEGER NOT NULL DEFAULT 0")
```

Register migration in `AppModule.provideDatabase()`.

Extend `SettingsUiState`:

```kotlin
val realDebridApiKey: String = "",
val realDebridEnabled: Boolean = false,
val isTestingRealDebridConnection: Boolean = false,
val realDebridConnectionMessage: String? = null,
val realDebridConnectionError: Boolean = false,
```

**Verification:**

Run:

```bash
ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_ROOT=$PWD/.android-sdk GRADLE_USER_HOME=$PWD/.gradle-home ./gradlew testDebugUnitTest --tests '*Settings*' --no-daemon
```

Expected: existing settings tests pass; new settings state compiles.

---

### Task 3: Add Real-Debrid API client and auth check repository

**Objective:** Make Settings able to validate a typed Real-Debrid token without saving it first.

**Files:**
- Create: `app/src/main/java/com/forgeandfable/data/remote/RealDebridApi.kt`
- Create: `app/src/main/java/com/forgeandfable/data/remote/model/RealDebridModels.kt`
- Create: `app/src/main/java/com/forgeandfable/data/repository/RealDebridRepository.kt`
- Modify: `app/src/main/java/com/forgeandfable/di/AppModule.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/settings/SettingsViewModel.kt`
- Test: `app/src/test/java/com/forgeandfable/data/repository/RealDebridRepositoryTest.kt`

**Implementation guidance:**

Add Hilt qualifier:

```kotlin
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class RealDebridApiClient
```

Add OkHttp client using provider-aware token interceptor:

```kotlin
.addInterceptor(TokenInterceptor(debridTokenProvider, DebridProviderKey.REAL_DEBRID))
```

Retrofit base URL:

```kotlin
.baseUrl("https://api.real-debrid.com/rest/1.0/")
```

API shape:

```kotlin
interface RealDebridApi {
    @GET("user")
    suspend fun getUser(): Response<ResponseBody>

    @GET("user")
    suspend fun getUser(@Header("Authorization") authorization: String): Response<ResponseBody>
}
```

Repository auth check mirrors TorBox:

```kotlin
suspend fun checkAuth(apiKey: String): Result<Boolean>
```

Rules:

- Blank key fails without network call.
- Typed key uses explicit `Authorization: Bearer <trimmed>`.
- 2xx means verified.
- 401/403 means invalid.
- Other failures include a short response-body snippet.

**Verification:**

Run:

```bash
ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_ROOT=$PWD/.android-sdk GRADLE_USER_HOME=$PWD/.gradle-home ./gradlew testDebugUnitTest --tests '*RealDebridRepositoryTest*' --no-daemon
```

Expected: auth tests pass.

---

### Task 4: Add Real-Debrid settings UI

**Objective:** Let the user enter, test, enable, save, and clear a Real-Debrid token.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/settings/SettingsScreen.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/settings/SettingsViewModel.kt`

**Implementation guidance:**

Mirror the TorBox settings section, but keep labels explicit:

- `Real-Debrid`
- `Enable Real-Debrid`
- `Real-Debrid API token`
- `Test Real-Debrid`
- success: `Real-Debrid connection verified`
- blank: `Enter a Real-Debrid API token first`
- invalid: `Real-Debrid API token is invalid`

Do not log, toast, or display the raw token.

**Verification:**

Run focused Compose compile/tests if available, otherwise full unit compile:

```bash
ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_ROOT=$PWD/.android-sdk GRADLE_USER_HOME=$PWD/.gradle-home ./gradlew testDebugUnitTest --no-daemon
```

Expected: compile passes, existing settings UI behavior unchanged for TorBox.

---

## Phase 2 — Real-Debrid domain and repository flow

### Task 5: Model Real-Debrid torrent responses

**Objective:** Parse Real-Debrid torrent list/info/add responses safely.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/remote/RealDebridApi.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/remote/model/RealDebridModels.kt`
- Test: `app/src/test/java/com/forgeandfable/data/remote/model/RealDebridModelsTest.kt`

**Models to include:**

```kotlin
@Serializable
data class RealDebridTorrent(
    val id: String,
    val filename: String? = null,
    val hash: String? = null,
    val bytes: Long? = null,
    val status: String? = null,
    val links: List<String> = emptyList(),
    val files: List<RealDebridTorrentFile> = emptyList(),
)

@Serializable
data class RealDebridTorrentFile(
    val id: Int,
    val path: String? = null,
    val bytes: Long? = null,
    val selected: Int? = null,
)

@Serializable
data class RealDebridAddMagnetResponse(
    val id: String,
    val uri: String? = null,
)

@Serializable
data class RealDebridUnrestrictResponse(
    val id: String? = null,
    val filename: String? = null,
    val mimeType: String? = null,
    val filesize: Long? = null,
    val link: String? = null,
    val download: String? = null,
)
```

Use `@SerialName` where Real-Debrid names differ.

**Verification:**

Run:

```bash
ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_ROOT=$PWD/.android-sdk GRADLE_USER_HOME=$PWD/.gradle-home ./gradlew testDebugUnitTest --tests '*RealDebridModelsTest*' --no-daemon
```

If the command above is typoed by Codex, correct it to use `GRADLE_USER_HOME=$PWD/.gradle-home`; this is a known easy slip.

---

### Task 6: Implement Real-Debrid magnet add/info/select/unrestrict methods

**Objective:** Repository can add a magnet, inspect file candidates, select one/all files, and produce a direct app-download URL.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/remote/RealDebridApi.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/repository/RealDebridRepository.kt`
- Test: `app/src/test/java/com/forgeandfable/data/repository/RealDebridRepositoryTest.kt`

**API methods:**

```kotlin
@GET("torrents")
suspend fun torrents(): Response<List<RealDebridTorrent>>

@GET("torrents/info/{id}")
suspend fun torrentInfo(@Path("id") id: String): Response<RealDebridTorrent>

@GET("torrents/instantAvailability/{hash}")
suspend fun instantAvailability(@Path("hash") hash: String): Response<ResponseBody>

@FormUrlEncoded
@POST("torrents/addMagnet")
suspend fun addMagnet(@Field("magnet") magnet: String): Response<RealDebridAddMagnetResponse>

@FormUrlEncoded
@POST("torrents/selectFiles/{id}")
suspend fun selectFiles(@Path("id") id: String, @Field("files") files: String): Response<ResponseBody>

@FormUrlEncoded
@POST("unrestrict/link")
suspend fun unrestrictLink(@Field("link") link: String): Response<RealDebridUnrestrictResponse>
```

**Repository methods:**

```kotlin
suspend fun addMagnet(magnet: String): Result<RealDebridCreateResult>
suspend fun fetchTorrent(id: String): Result<RealDebridTorrent?>
suspend fun resolveDownloadUrl(torrentId: String, fileId: Int? = null): Result<RealDebridDownloadUrlResolution>
suspend fun unrestrict(link: String): Result<RealDebridDownloadUrlResolution>
```

**File selection policy:**

- Prefer audiobook/book extensions: `.m4b`, `.mp3`, `.m4a`, `.aac`, `.ogg`, `.opus`, `.epub`, `.pdf`.
- Ignore obvious junk: samples, images, nfo, txt, cue, playlists unless no other file exists.
- If one candidate exists, select it.
- If multiple candidates exist, return a file list to the UI for selection, same user pattern as TorBox.
- If Real-Debrid already returns usable `links`, unrestrict the chosen link.

**Verification:**

Run repository tests.

---

### Task 7: Add Real-Debrid identity fields without disrupting existing TorBox rows

**Objective:** Persist Real-Debrid retry/resume identity on library items.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/data/local/entity/LibraryItemEntity.kt`
- Modify: `app/src/main/java/com/forgeandfable/domain/model/LibraryItem.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/local/AppDatabase.kt`
- Modify any mapper files that convert entity/domain if present.
- Test: add/update migration/entity tests if present.

**Implementation guidance:**

Add additive fields:

```kotlin
@ColumnInfo(name = "real_debrid_torrent_id")
val realDebridTorrentId: String? = null,

@ColumnInfo(name = "real_debrid_file_id")
val realDebridFileId: Int? = null,
```

Add `ContentSource.REAL_DEBRID`:

```kotlin
enum class ContentSource {
    TORBOX, REAL_DEBRID, CUSTOM_SCRAPER, AUDIBLE, OPEN_LIBRARY, GOOGLE_BOOKS, LOCAL
}
```

Bump DB version from `7` to `8`, add `MIGRATION_7_8`:

```kotlin
db.execSQL("ALTER TABLE library_items ADD COLUMN real_debrid_torrent_id TEXT")
db.execSQL("ALTER TABLE library_items ADD COLUMN real_debrid_file_id INTEGER")
```

Do not remove or reinterpret `torbox_torrent_id` / `torbox_file_id` in this pass.

**Verification:**

Run unit tests and check generated schema if Room exports one:

```bash
ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_ROOT=$PWD/.android-sdk GRADLE_USER_HOME=$PWD/.gradle-home ./gradlew testDebugUnitTest --no-daemon
```

Before commit, remove accidental generated schema files if they are not intended, following existing repo practice.

---

## Phase 3 — Source action routing and download integration

### Task 8: Introduce source action provider routing

**Objective:** Centralize whether a source should use TorBox, Real-Debrid, direct download, or be unavailable.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/detail/DownloadSourcePolicy.kt`
- Test: `app/src/test/java/com/forgeandfable/ui/screens/detail/DownloadSourcePolicyTest.kt`

**Implementation guidance:**

Add a small action model:

```kotlin
enum class DownloadProvider { TORBOX, REAL_DEBRID }

sealed interface DownloadSourceAction {
    data class AddToProvider(val provider: DownloadProvider) : DownloadSourceAction
    data class DownloadFromProvider(val provider: DownloadProvider) : DownloadSourceAction
    data object Resume : DownloadSourceAction
    data object Unavailable : DownloadSourceAction
}
```

Or keep it simpler if Codex finds this too invasive, but the policy must answer:

- existing TorBox direct source -> `Download`
- existing TorBox magnet path -> `Add to TorBox`
- Real-Debrid persisted item -> `Download`
- magnet + Real-Debrid enabled + TorBox not enabled/preferred -> `Add to Real-Debrid`
- neither provider enabled -> `Unavailable` or `TorBox/Real-Debrid required`

**Important:** Do not silently change existing TorBox labels. Existing tests should still prove:

- TorBox-origin rows show `Download`, not `TorBox only`.
- generic non-TorBox HTTP direct sources still do not download unless routed through a provider.

---

### Task 9: Add Real-Debrid path to BookDetailViewModel

**Objective:** Let a source row add/download through Real-Debrid from Book Detail.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/detail/BookDetailViewModel.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/detail/BookDetailScreen.kt` only if pending file chooser state needs provider label support.
- Test existing: `app/src/test/java/com/forgeandfable/ui/screens/detail/DownloadSourcePolicyTest.kt`
- Add ViewModel tests if project already has a pattern for them.

**Implementation guidance:**

Inject:

```kotlin
private val realDebridRepository: RealDebridRepository,
private val debridTokenProvider: DebridTokenProvider,
```

Add helper methods parallel to TorBox but provider-specific:

```kotlin
private suspend fun submitRealDebridMagnet(remote: String): RealDebridCreateResult?
private suspend fun waitForRealDebridAndMaybeDownload(item: LibraryItemEntity, manual: Boolean)
private suspend fun downloadRealDebridSource(item: LibraryItemEntity)
private suspend fun downloadRealDebridFile(item: LibraryItemEntity, file: RealDebridDownloadableFile)
```

Behavior:

1. On magnet source action, set `sourceActionMessage = "Starting Real-Debrid download..."` immediately.
2. Add magnet to Real-Debrid.
3. Save/update library item with:
   - `source = ContentSource.REAL_DEBRID` for Real-Debrid-origin rows, or preserve original source with Real-Debrid IDs if better for dedupe.
   - `realDebridTorrentId = createResult.id`
   - `downloadStatus = QUEUED` / `WAITING` / `READY` / `DOWNLOADING` as appropriate.
4. Poll `torrents/info/{id}` a small number of times like TorBox.
5. If multiple candidate files exist, reuse pending file chooser UI but label it generically: `Choose a file to download`.
6. Resolve/unrestrict direct link.
7. Call `appStorageDownloader.downloadToAppStorage(url = resolved.downloadUrl, fileNameHint = ..., bearerToken = null)` unless Real-Debrid download URL explicitly requires Bearer. Prefer no Bearer for unrestricted direct URL; keep token out of third-party hoster download requests unless required.
8. Mark downloaded with `localFilePath`, `remoteUrl = resolved.downloadUrl`, `downloadStatus = DOWNLOADED`.

**Failure messages:**

- Missing token: `Add your Real-Debrid API token in Settings before downloading.`
- Add magnet failure: include Real-Debrid response body snippet.
- No supported files: `Real-Debrid is ready but no book/audio files were found.`
- Unrestrict failure: `Real-Debrid could not generate a download link: <message>`

---

### Task 10: Add Real-Debrid download/resume path to LibraryViewModel

**Objective:** Library-side imported Real-Debrid items can download/retry the same way TorBox inbox items do.

**Files:**
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/home/LibraryViewModel.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/home/LibraryScreen.kt`

**Implementation guidance:**

Add functions parallel to TorBox, but avoid duplicating too much naming into UI state if possible:

```kotlin
fun addRealDebridTorrentToLibrary(torrent: RealDebridRemoteItem)
private suspend fun downloadDirectRealDebridSource(item: LibraryItemEntity)
private suspend fun markRealDebridDownloadFailed(item: LibraryItemEntity, message: String)
```

If state grows ugly (`torBoxDownloadingId`, `realDebridDownloadingId`, etc.), introduce generic fields:

```kotlin
val providerDownloadingId: String? = null
val providerDownloadProgress: Float? = null
val providerDownloadError: String? = null
```

Do this only if it reduces duplication; do not rewrite the whole Library state surface for aesthetics.

---

## Phase 4 — Optional Real-Debrid inbox / queue

### Task 11: Map Real-Debrid remote torrents into Library inbox items

**Objective:** Show user-owned Real-Debrid torrents below the Library grid, similar to TorBox inbox.

**Files:**
- Create: `app/src/main/java/com/forgeandfable/domain/model/RealDebridSourceIdentity.kt`
- Modify: `app/src/main/java/com/forgeandfable/data/repository/RealDebridRepository.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/home/LibraryViewModel.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/screens/home/LibraryScreen.kt`
- Test: `app/src/test/java/com/forgeandfable/data/repository/RealDebridRepositoryTest.kt`

**Identity format:**

Use stable source IDs that cannot collide with TorBox:

```text
realdebrid:torrent:<torrentId>
realdebrid:torrent:<torrentId>:file:<fileId>
```

Map remote files into `LibraryItemEntity` with:

- `source = ContentSource.REAL_DEBRID`
- `sourceId = realdebrid:torrent:...`
- `realDebridTorrentId = torrent.id`
- `realDebridFileId = file.id`
- `remoteUrl = first matching link if known, else null`
- `downloadStatus = READY` if links exist, else `WAITING`/`QUEUED` based on RD status.

Filter out already-saved library rows by `source + sourceId` exactly like TorBox.

---

### Task 12: Add Real-Debrid queue/status screen only if needed

**Objective:** If Library inbox is not enough, add status visibility for Real-Debrid torrents.

**Files:**
- Create: `app/src/main/java/com/forgeandfable/ui/screens/realdebrid/RealDebridQueueViewModel.kt`
- Create: `app/src/main/java/com/forgeandfable/ui/screens/realdebrid/RealDebridQueueScreen.kt`
- Modify: `app/src/main/java/com/forgeandfable/ui/navigation/AppNavigation.kt`

**Guidance:**

This is optional. Prefer a small Library inbox first. Only add a dedicated queue screen if users need explicit RD status troubleshooting.

---

## Phase 5 — Tests, safety review, and verification

### Task 13: Add regression tests for provider labels and no TorBox regressions

**Objective:** Prove Real-Debrid did not break existing TorBox paths.

**Files:**
- Modify: `app/src/test/java/com/forgeandfable/ui/screens/detail/DownloadSourcePolicyTest.kt`
- Modify: `app/src/test/java/com/forgeandfable/ui/model/LibraryItemDisplayStateTest.kt` if labels/status badges change.

**Test cases:**

- TorBox direct row still labels `Download`.
- TorBox magnet still labels `Add to TorBox` when TorBox selected/enabled.
- Real-Debrid persisted row labels `Download`.
- Magnet labels `Add to Real-Debrid` when RD is enabled and selected/preferred.
- No provider enabled -> no false direct HTTP download.
- `ContentSource.REAL_DEBRID` rows are not treated as `CUSTOM_SCRAPER` duplicates.

---

### Task 14: Run static review before pushing

**Objective:** Catch compile/API mistakes before CI.

**Files:**
- No direct edits unless review finds issues.

**Commands:**

```bash
git diff --stat
git diff -- app/src/main/java app/src/test/java
```

Ask Codex for a static review of touched Kotlin files, specifically checking:

- Hilt qualifiers and provider bindings compile.
- Retrofit annotations match imports.
- Room migration/version list is complete.
- Existing TorBox token injection still uses TorBox token.
- Real-Debrid typed test auth does not accidentally use saved TorBox token.
- `assertEquals` float overloads have deltas where needed.
- New files are included in review via `git ls-files --others --exclude-standard`.

---

### Task 15: Run local tests or CI fallback

**Objective:** Verify implementation.

**Preferred local command:**

```bash
mkdir -p .android-sdk .gradle-home
yes | sdkmanager --sdk_root=$PWD/.android-sdk 'platforms;android-34'
ANDROID_HOME=$PWD/.android-sdk ANDROID_SDK_ROOT=$PWD/.android-sdk GRADLE_USER_HOME=$PWD/.gradle-home ./gradlew testDebugUnitTest --no-daemon
```

**Cleanup before commit:**

```bash
rm -rf .android-sdk .gradle-home app/schemas/com.forgeandfable.data.local.AppDatabase/7.json app/schemas/com.forgeandfable.data.local.AppDatabase/8.json
git status --short --branch
```

Only remove generated schema files if the repo is not tracking schemas for the current migration strategy. If Room schema files are expected, keep and review them.

**CI fallback:**

If local Android tooling fails because of sandbox/network/SDK limits, push after Codex static review and verify GitHub Actions:

```bash
gh run list --workflow build.yml --branch main --limit 3
gh run watch <run-id> --exit-status
```

If Actions fails, pull exact logs:

```bash
gh run view <run-id> --log-failed
```

Then send the concrete compiler/test error back to Codex for a follow-up fix.

---

## Suggested Commit Breakdown

1. `feat: add provider-aware debrid token storage`
2. `feat: add real-debrid settings and auth check`
3. `feat: add real-debrid repository torrent flow`
4. `feat: persist real-debrid library identity`
5. `feat: route source downloads through real-debrid`
6. `feat: show real-debrid library inbox` — optional
7. `test: cover debrid provider routing`

---

## Implementation Order Recommendation

Best order:

1. Token/storage/settings auth first.
2. Repository flow second, fully unit-tested without UI.
3. Persistence fields third.
4. Book Detail source actions fourth.
5. Library inbox last.

Reason: if Real-Debrid auth or torrent semantics differ from docs, we find that before touching the nastier UI/download paths.
