# Investigate and fix HTTP 400 when adding a magnet through TorBox

## Background
The ForgeAndFable Android app lets users add "sources" (audiobooks/ebooks) from scrapers. For magnet links, the app sends them through TorBox (a debrid service) to download. Users get an HTTP 400 error, but the current code swallows the error body.

## The Add Flow (BookDetailViewModel.addSource)
1. Gets `target.remoteUrl` from the search result
2. If it starts with `magnet:`, calls `torBoxRepository.createTorrent(remote)` 
3. On success (gets torrentId back), calls `torBoxRepository.requestDownloadUrl(token, torrentId)`
4. Downloads the URL to app storage

## Key Files to Read (all under ~/ForgeAndFable/)
- app/src/main/java/com/forgeandfable/ui/screens/detail/BookDetailViewModel.kt
- app/src/main/java/com/forgeandfable/data/repository/TorBoxRepository.kt
- app/src/main/java/com/forgeandfable/data/remote/TorBoxApi.kt
- app/src/main/java/com/forgeandfable/data/remote/model/TorBoxModels.kt
- app/src/main/java/com/forgeandfable/di/AppModule.kt
- app/src/main/java/com/forgeandfable/data/remote/auth/TokenInterceptor.kt

## Known Facts
- `createtorrent` endpoint: `POST /v1/api/torrents/createtorrent` — multipart/form-data with field `magnet` (string)
- `requestdl` endpoint: `GET /v1/api/torrents/requestdl` — query params: token, torrent_id, file_id, zip_link, redirect
- Both 200 responses have empty OpenAPI schema (could be anything)
- Both current Retrofit methods return `TorBoxDownloadResponse` (same model, reused)
- Custom serializer handles `data` being either JsonObject or JsonPrimitive string
- HttpLoggingInterceptor is set to BASIC level in DEBUG builds
- TokenInterceptor attaches Bearer token from EncryptedTokenProvider
- User has TorBox API key configured in Settings

## What's Wrong / What to Investigate

### Issue 1: We don't know which endpoint returns 400
The 400 could come from `createTorrent` or `requestDownload`. Both are wrapped in `runCatching` which converts HttpException to Result.failure, but the response body from TorBox is lost.

**Fix**: Add proper HTTP error handling that captures the response body from TorBox API errors. Use `retrofit2.Response<T>` wrapper or catch the body from HttpException.

### Issue 2: createtorrent might return a different response shape than requestdl
Both use `TorBoxDownloadResponse` but the `createtorrent` response might return:
- `{"success": true, "data": {"id": 123}}` (field named `id` not `torrent_id`)
- `{"success": true, "data": 123}` (data is just an integer)
- `{"success": true, "torrent_id": 123}` (torrent_id at top level, not in data)

Since the schema is empty `{}`, we have no way to know without testing or docs.

**Fix**: Create a separate `TorBoxCreateTorrentResponse` model if needed, or make the repository handle various response shapes gracefully.

### Issue 3: Response body from 400 errors is swallowed
When Retrofit gets a non-2xx response, it throws `HttpException` which has a `response()` method containing the error body. This is not being extracted currently.

**Fix**: Capture the error body content and include it in the thrown exception message so users see "TorBox says: invalid magnet" instead of just "HTTP 400".

## Tasks
1. Read all relevant source files
2. Research TorBox API createTorrent response format (look at any docs, examples, or test with curl if possible)
3. Implement fixes:
   a. Better error handling that surfaces the TorBox error response body
   b. Separate response model for createtorrent if response shape differs from requestdl
   c. Handle both possible response shapes gracefully
4. Update tests if models change (in app/src/test/)
5. Ensure existing tests still pass conceptually (we can't run them in sandbox)
6. Explain what you found and what you changed

## Constraints
- Use kotlinx.serialization annotations (not Gson/Moshi)
- Hilt DI stays as-is (qualifier annotations @PublicApiClient, @TorBoxApiClient)
- Don't change the fundamental architecture
