package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.model.TorBoxMyListResponse
import com.forgeandfable.data.remote.model.TorBoxQueuedTorrent
import com.forgeandfable.data.remote.model.TorBoxTorrent
import com.forgeandfable.data.remote.model.isCachedFor
import com.forgeandfable.data.remote.model.resolvedItemId
import com.forgeandfable.data.remote.model.resolvedTorrentId
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.security.SensitiveDataRedactor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Thin wrapper around the TorBox Retrofit API.
 * TorBox is a torrent/debrid service — it returns torrent/file data,
 * not book metadata. We infer book info from filenames.
 */
class TorBoxRepository(
    private val torBoxApi: TorBoxApi,
) {

    /** Fetch the user's TorBox torrent list and map to local library entities. */
    suspend fun fetchMyLibrary(): Result<List<LibraryItemEntity>> = runCatching {
        val response = torBoxApi.myDownloads()
        if (!response.success || response.data == null) {
            throw Exception(SensitiveDataRedactor.redactMessage(response.detail) ?: "Failed to fetch TorBox library")
        }
        response.data.flatMap { torrent -> mapTorrent(torrent) }
    }

    /** Check if a hash is cached on TorBox. */
    suspend fun checkCached(hash: String): Result<Boolean> = runCatching {
        val response = torBoxApi.checkCached(hash)
        if (response.success) {
            response.isCachedFor(hash)
        } else {
            throw Exception(SensitiveDataRedactor.redactMessage(response.detail) ?: "Cache check failed")
        }
    }

    /** Submit a magnet link to TorBox. */
    suspend fun createTorrent(magnet: String): Result<Int> = runCatching {
        val result = submitTorrent(magnet).getOrThrow()
        result.torrentId ?: throw Exception("No TorBox torrent id returned")
    }

    suspend fun submitTorrent(magnet: String): Result<TorBoxCreateResult> = runCatching {
        val response = torBoxApi.createTorrent(
            magnet = magnet.toRequestBody("text/plain".toMediaType()),
            asQueued = "false".toRequestBody("text/plain".toMediaType()),
            seed = "1".toRequestBody("text/plain".toMediaType()),
        ).bodyOrThrow("Create torrent")
        if (response.success) {
            TorBoxCreateResult(
                torrentId = response.data?.resolvedTorrentId,
                hash = response.data?.hash ?: extractInfoHash(magnet),
                detail = SensitiveDataRedactor.redactMessage(response.detail),
            )
        } else {
            throw Exception(torBoxMessage(response.detail, response.error, "Failed to create torrent"))
        }
    }

    suspend fun submitUsenet(link: String, name: String? = null): Result<TorBoxCreateResult> =
        submitSource(
            sourceType = TorBoxSourceType.USENET,
            link = link,
            name = name,
            action = "Create Usenet download",
            defaultError = "Failed to create Usenet download",
        )

    suspend fun submitWebDownload(link: String, name: String? = null): Result<TorBoxCreateResult> =
        submitSource(
            sourceType = TorBoxSourceType.WEBDL,
            link = link,
            name = name,
            action = "Create WebDL download",
            defaultError = "Failed to create WebDL download",
        )

    private suspend fun submitSource(
        sourceType: TorBoxSourceType,
        link: String,
        name: String?,
        action: String,
        defaultError: String,
    ): Result<TorBoxCreateResult> = runCatching {
        val response = when (sourceType) {
            TorBoxSourceType.TORRENT -> torBoxApi.createTorrent(
                magnet = link.toRequestBody("text/plain".toMediaType()),
                asQueued = "false".toRequestBody("text/plain".toMediaType()),
                seed = "1".toRequestBody("text/plain".toMediaType()),
            )
            TorBoxSourceType.USENET -> torBoxApi.createUsenetDownload(
                link = link.toRequestBody("text/plain".toMediaType()),
                name = name?.takeIf { it.isNotBlank() }?.toRequestBody("text/plain".toMediaType()),
                asQueued = "false".toRequestBody("text/plain".toMediaType()),
            )
            TorBoxSourceType.WEBDL -> torBoxApi.createWebDownload(
                link = link,
                name = name?.takeIf { it.isNotBlank() },
                asQueued = false,
            )
        }.bodyOrThrow(action)
        if (response.success) {
            TorBoxCreateResult(
                sourceType = sourceType,
                torrentId = response.data?.resolvedItemId,
                hash = response.data?.hash ?: link.takeIf { sourceType == TorBoxSourceType.TORRENT }?.let {
                    extractInfoHash(it)
                },
                detail = SensitiveDataRedactor.redactMessage(response.detail),
            )
        } else {
            throw Exception(torBoxMessage(response.detail, response.error, defaultError))
        }
    }

    /** Request a download URL for a specific torrent file. */
    suspend fun requestDownloadUrl(
        token: String,
        torrentId: Int,
        fileId: Int = 0,
    ): Result<String> = runCatching {
        val response = torBoxApi.requestDownload(
            token = token,
            torrentId = torrentId,
            fileId = fileId,
        ).bodyOrThrow("Request download URL")
        if (response.success && response.data != null) {
            response.data.url ?: throw Exception("No download URL returned")
        } else {
            throw Exception(torBoxMessage(response.detail, response.error, "Download request failed"))
        }
    }

    /** Request a download URL for a source-specific TorBox file. */
    suspend fun requestDownloadUrl(
        token: String,
        sourceType: TorBoxSourceType,
        itemId: Int,
        fileId: Int = 0,
    ): Result<String> = runCatching {
        val response = when (sourceType) {
            TorBoxSourceType.TORRENT -> torBoxApi.requestDownload(
                token = token,
                torrentId = itemId,
                fileId = fileId,
            )
            TorBoxSourceType.USENET -> torBoxApi.requestUsenetDownload(
                token = token,
                usenetId = itemId,
                fileId = fileId,
            )
            TorBoxSourceType.WEBDL -> torBoxApi.requestWebDownload(
                token = token,
                webId = itemId,
                fileId = fileId,
            )
        }.bodyOrThrow("Request download URL")
        if (response.success && response.data != null) {
            response.data.url ?: throw Exception("No download URL returned")
        } else {
            throw Exception(torBoxMessage(response.detail, response.error, "Download request failed"))
        }
    }

    suspend fun resolveDownloadUrl(
        token: String,
        torrentId: Int?,
        fileId: Int?,
        remoteUrl: String?,
    ): Result<TorBoxDownloadUrlResolution> {
        val fallbackUrl = remoteUrl?.takeIf { it.isNotBlank() }
        if (torrentId == null) {
            return fallbackUrl?.let { Result.success(TorBoxDownloadUrlResolution(it)) }
                ?: Result.failure(IllegalStateException("TorBox did not provide a torrent ID or download URL."))
        }

        val requestResult = requestDownloadUrl(token, torrentId, fileId ?: 0)
        val requestedUrl = requestResult.getOrNull()
        if (!requestedUrl.isNullOrBlank()) {
            return Result.success(TorBoxDownloadUrlResolution(requestedUrl))
        }

        val requestError = requestResult.exceptionOrNull()?.message ?: "Failed to request TorBox download URL"
        return fallbackUrl?.let {
            Result.success(TorBoxDownloadUrlResolution(it, requestError))
        } ?: Result.failure(IllegalStateException(requestError))
    }

    suspend fun resolveDownloadUrl(
        token: String,
        sourceType: TorBoxSourceType,
        itemId: Int?,
        fileId: Int?,
        remoteUrl: String?,
    ): Result<TorBoxDownloadUrlResolution> {
        if (sourceType == TorBoxSourceType.TORRENT) {
            return resolveDownloadUrl(
                token = token,
                torrentId = itemId,
                fileId = fileId,
                remoteUrl = remoteUrl,
            )
        }

        val fallbackUrl = remoteUrl?.takeIf { it.isNotBlank() }
        if (itemId == null) {
            return fallbackUrl?.let { Result.success(TorBoxDownloadUrlResolution(it)) }
                ?: Result.failure(IllegalStateException("TorBox did not provide a ${sourceType.label} ID or download URL."))
        }

        val requestResult = requestDownloadUrl(token, sourceType, itemId, fileId ?: 0)
        val requestedUrl = requestResult.getOrNull()
        if (!requestedUrl.isNullOrBlank()) {
            return Result.success(TorBoxDownloadUrlResolution(requestedUrl))
        }

        val requestError = requestResult.exceptionOrNull()?.message ?: "Failed to request TorBox download URL"
        return fallbackUrl?.let {
            Result.success(TorBoxDownloadUrlResolution(it, requestError))
        } ?: Result.failure(IllegalStateException(requestError))
    }

    /** Quick auth check — verifies the API key is valid. */
    suspend fun checkAuth(): Result<Boolean> = runCatching {
        val response = torBoxApi.getUser()
        response.isSuccessful
    }

    /** Quick auth check using a one-off API key without mutating saved credentials. */
    suspend fun checkAuth(apiKey: String): Result<Boolean> = runCatching {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw IllegalArgumentException("API key is required")
        }
        val response = torBoxApi.getUser("Bearer $trimmedKey")
        if (!response.isSuccessful) {
            throw Exception("TorBox API key is invalid or the connection failed")
        }
        true
    }

    /** Fetch raw torrent list for browsing (no auto-import). */
    suspend fun fetchRawTorrents(bypassCache: Boolean = false): Result<List<TorBoxTorrent>> = runCatching {
        val response = torBoxApi.myDownloads(bypassCache = bypassCache)
        if (!response.success || response.data == null) {
            throw Exception(SensitiveDataRedactor.redactMessage(response.detail) ?: "Failed to fetch TorBox library")
        }
        response.data
    }

    suspend fun fetchRemoteQueueDownloads(bypassCache: Boolean = false): Result<List<TorBoxRemoteItem>> = runCatching {
        val torrents = torBoxApi.myDownloads(bypassCache = bypassCache).remoteItemsOrThrow(
            sourceType = TorBoxSourceType.TORRENT,
            failureLabel = "TorBox torrents library",
        )
        val usenet = torBoxApi.usenetDownloads(bypassCache = bypassCache).remoteItemsOrThrow(
            sourceType = TorBoxSourceType.USENET,
            failureLabel = "TorBox Usenet library",
        )
        val webDl = torBoxApi.webDownloads(bypassCache = bypassCache).remoteItemsOrThrow(
            sourceType = TorBoxSourceType.WEBDL,
            failureLabel = "TorBox WebDL library",
        )
        torrents + usenet + webDl
    }

    suspend fun fetchRemoteInboxItems(bypassCache: Boolean = false): Result<List<TorBoxRemoteItem>> = runCatching {
        val torrents = torBoxApi.myDownloads(bypassCache = bypassCache).remoteItemsOrThrow(
            sourceType = TorBoxSourceType.TORRENT,
            failureLabel = "TorBox torrents library",
        )
        val usenet = torBoxApi.usenetDownloads(bypassCache = bypassCache).remoteItemsOrThrow(
            sourceType = TorBoxSourceType.USENET,
            failureLabel = "TorBox Usenet library",
        )
        val webDl = torBoxApi.webDownloads(bypassCache = bypassCache).remoteItemsOrThrow(
            sourceType = TorBoxSourceType.WEBDL,
            failureLabel = "TorBox WebDL library",
        )
        torrents + usenet + webDl
    }

    /** Filter raw torrents to book/audiobook candidates before Discover renders them. */
    fun filterBrowseableBookTorrents(torrents: List<TorBoxTorrent>): List<TorBoxTorrent> =
        torrents.filter { torrent -> isBookTorrent(torrent) }

    fun filterBrowseableBookRemoteItems(items: List<TorBoxRemoteItem>): List<TorBoxRemoteItem> =
        items.filter { remoteItem -> isBookTorrent(remoteItem.item) }

    /** Fetch raw queued torrents for status screens and targeted queue checks. */
    suspend fun fetchQueuedDownloads(): Result<List<TorBoxQueuedTorrent>> = runCatching {
        fetchQueuedDownloads(TorBoxSourceType.TORRENT).getOrThrow().map { it.item }
    }

    suspend fun fetchQueuedDownloads(
        sourceType: TorBoxSourceType,
    ): Result<List<TorBoxQueuedRemoteItem>> = runCatching {
        val response = torBoxApi.queuedDownloads(type = sourceType.queueType)
        if (!response.success || response.data == null) {
            throw Exception(
                SensitiveDataRedactor.redactMessage(response.detail)
                    ?: "Failed to fetch TorBox ${sourceType.label} queue",
            )
        }
        response.data.map { item -> TorBoxQueuedRemoteItem(sourceType, item) }
    }

    suspend fun fetchAllQueuedDownloads(): Result<List<TorBoxQueuedRemoteItem>> = runCatching {
        TorBoxSourceType.entries.flatMap { sourceType ->
            fetchQueuedDownloads(sourceType).getOrThrow()
        }
    }

    suspend fun fetchTorrent(torrentId: Int): Result<TorBoxTorrent?> = runCatching {
        fetchTorrent(torrentId = torrentId, hash = null).getOrThrow()
    }

    suspend fun fetchTorrent(torrentId: Int?, hash: String?): Result<TorBoxTorrent?> = runCatching {
        fetchRemoteItem(TorBoxSourceType.TORRENT, torrentId, hash).getOrThrow()
    }

    suspend fun fetchRemoteItem(
        sourceType: TorBoxSourceType,
        itemId: Int?,
        hash: String? = null,
    ): Result<TorBoxTorrent?> = runCatching {
        val response = when (sourceType) {
            TorBoxSourceType.TORRENT -> torBoxApi.myDownloads(bypassCache = true)
            TorBoxSourceType.USENET -> torBoxApi.usenetDownloads(bypassCache = true)
            TorBoxSourceType.WEBDL -> torBoxApi.webDownloads(bypassCache = true)
        }
        if (!response.success || response.data == null) {
            throw Exception(
                SensitiveDataRedactor.redactMessage(response.detail)
                    ?: "Failed to fetch TorBox ${sourceType.label}",
            )
        }
        response.data.firstOrNull { torrent ->
            (itemId != null && torrent.id == itemId) ||
                (!hash.isNullOrBlank() && torrent.hash.equals(hash, ignoreCase = true))
        }
    }

    suspend fun isQueued(torrentId: Int?, hash: String?): Result<Boolean> = runCatching {
        isQueued(TorBoxSourceType.TORRENT, torrentId, hash).getOrThrow()
    }

    suspend fun isQueued(
        sourceType: TorBoxSourceType,
        itemId: Int?,
        hash: String?,
    ): Result<Boolean> = runCatching {
        fetchQueuedDownloads(sourceType).getOrThrow().any { queued ->
            (itemId != null && queued.item.id == itemId) ||
                (!hash.isNullOrBlank() && queued.item.hash.equals(hash, ignoreCase = true)) ||
                (!hash.isNullOrBlank() && queued.item.magnet?.contains(hash, ignoreCase = true) == true)
        }
    }

    /** Map a single TorBox torrent to library item entities (public for discover). */
    fun mapTorrentToItems(torrent: TorBoxTorrent): List<LibraryItemEntity> = mapTorrent(torrent)

    fun mapRemoteItemToItems(item: TorBoxRemoteItem): List<LibraryItemEntity> =
        mapTorrent(item.item, item.sourceType)

    fun listDownloadableFiles(torrent: TorBoxTorrent): List<TorBoxDownloadableFile> =
        torrent.files.orEmpty()
            .filter { file -> isAllowedFile(file.name) }
            .map { file ->
                TorBoxDownloadableFile(
                    id = file.id,
                    name = file.name,
                    path = file.path,
                    size = file.size ?: 0L,
                    mediaType = inferMediaType(file.name),
                    format = inferFormat(file.name),
                    downloadUrl = file.downloadUrl,
                )
            }

    fun readiness(torrent: TorBoxTorrent): TorBoxReadiness {
        val files = listDownloadableFiles(torrent)
        val status = torrent.status.orEmpty()
        if (files.isNotEmpty() && torrent.downloadPresent == true) {
            return TorBoxReadiness.Ready(files)
        }
        if (files.any { !it.downloadUrl.isNullOrBlank() }) {
            return TorBoxReadiness.Ready(files)
        }
        if (status.contains("error", ignoreCase = true) ||
            status.contains("failed", ignoreCase = true) ||
            status.contains("dead", ignoreCase = true)
        ) {
            return TorBoxReadiness.Failed(status.ifBlank { "TorBox reported a failed torrent" })
        }
        return TorBoxReadiness.Waiting(status.ifBlank { "Waiting for TorBox" })
    }

    // ── Private ─────────────────────────────────────────────────

    companion object {
        // Supported content extensions (ebooks + audiobooks only, no video)
        private val AUDIO_EXTS = setOf(".mp3", ".m4b", ".m4a", ".aac", ".ogg", ".wav", ".flac")
        private val EBOOK_EXTS = setOf(".epub", ".pdf", ".mobi", ".cbr", ".cbz", ".azw3")
        private val VIDEO_EXTS = setOf(".mkv", ".mp4", ".avi", ".mov", ".wmv", ".flv",
            ".webm", ".m4v", ".ts", ".iso", ".bdmv", ".m2ts")
        private val MAGNET_HASH_REGEX = Regex("""xt=urn:btih:([^&]+)""", RegexOption.IGNORE_CASE)

        fun isAllowedFile(name: String): Boolean {
            val lower = name.lowercase()
            return AUDIO_EXTS.any { lower.endsWith(it) } ||
                   EBOOK_EXTS.any { lower.endsWith(it) }
        }

        fun isBookTorrent(torrent: TorBoxTorrent): Boolean {
            val files = torrent.files.orEmpty()
            return if (files.isNotEmpty()) {
                files.any { file -> isAllowedFile(file.name) || isAllowedFile(file.path.orEmpty()) }
            } else {
                hasBookNameSignal(torrent.name) && !isLikelyNonBookMedia(torrent.name)
            }
        }

        private fun isVideoFile(name: String): Boolean {
            val lower = name.lowercase()
            return VIDEO_EXTS.any { lower.endsWith(it) }
        }

        private fun isLikelyNonBookMedia(name: String): Boolean {
            val lower = name.lowercase()
            return isVideoFile(lower) ||
                Regex("""\b(s\d{1,2}e\d{1,2}|season\s*\d+|episode\s*\d+|complete\s+series)\b""")
                    .containsMatchIn(lower) ||
                Regex("""\b(1080p|2160p|720p|bluray|blu-ray|brrip|web[-_. ]?dl|hdtv|x264|x265|hevc)\b""")
                    .containsMatchIn(lower)
        }

        private fun hasBookNameSignal(name: String): Boolean {
            val lower = name.lowercase()
            return isAllowedFile(lower) ||
                Regex("""\b(audio\s*book|audiobook|e\s*book|ebook|book|novel|epub|mobi|azw3|m4b)\b""")
                    .containsMatchIn(lower) ||
                Regex("""\bby\s+[\p{L}][\p{L} .'-]+$""").containsMatchIn(name)
        }

        fun extractInfoHash(magnet: String): String? =
            MAGNET_HASH_REGEX.find(magnet)
                ?.groupValues
                ?.getOrNull(1)
                ?.takeIf { it.isNotBlank() }
    }

    private fun TorBoxMyListResponse.remoteItemsOrThrow(
        sourceType: TorBoxSourceType,
        failureLabel: String,
    ): List<TorBoxRemoteItem> {
        if (!success || data == null) {
            throw Exception(detail ?: "Failed to fetch $failureLabel")
        }
        return data.map { item -> TorBoxRemoteItem(sourceType, item) }
    }

    private fun mapTorrent(
        torrent: TorBoxTorrent,
        sourceType: TorBoxSourceType = TorBoxSourceType.TORRENT,
    ): List<LibraryItemEntity> {
        // Skip torrents that are clearly video — no files listed but name looks like video
        val files = torrent.files ?: emptyList()
        if (files.isEmpty()) {
            if (isVideoFile(torrent.name)) return emptyList()
            // No files listed — create a single item from torrent name
            val baseName = stripExt(torrent.name)
            val (title, author) = parseTitleAuthor(baseName)
            return listOf(
                LibraryItemEntity(
                    title = title,
                    author = author,
                    description = "",
                    mediaType = inferMediaType(torrent.name),
                    format = inferFormat(torrent.name),
                    source = ContentSource.TORBOX,
                    sourceId = sourceType.sourceId(torrent.id),
                    fileSize = torrent.size ?: 0L,
                    // The torrent/file identity is durable; provider download URLs are
                    // short-lived response data and are resolved again when needed.
                    remoteUrl = null,
                    torBoxTorrentId = torrent.id,
                )
            )
        }

        val allowedFiles = files.filter { file -> isAllowedFile(file.name) }
        val audioFiles = allowedFiles.filter { file -> isAudioFile(file.name) || isAudioFile(file.path.orEmpty()) }
        val nonGroupedFiles = if (audioFiles.size >= 2) {
            allowedFiles.filterNot { file -> audioFiles.any { audio -> audio.id == file.id } }
        } else {
            allowedFiles
        }

        val mappedItems = mutableListOf<LibraryItemEntity>()
        if (audioFiles.size >= 2) {
            val baseName = stripExt(torrent.name)
            val (title, author) = parseTitleAuthor(baseName)
            val formats = audioFiles.map { file -> inferFormat(file.name) }.distinct()
            val parts = audioFiles.map { file ->
                TorBoxAudioPart(
                    id = file.id,
                    displayName = file.name,
                    path = file.path,
                    size = file.size ?: 0L,
                    format = inferFormat(file.name),
                    downloadUrl = null,
                )
            }.sortedWith(TorBoxAudioParts.partComparator)
            mappedItems += LibraryItemEntity(
                title = title,
                author = author,
                description = "",
                mediaType = MediaType.AUDIOBOOK,
                format = formats.singleOrNull() ?: MediaFormat.UNKNOWN,
                source = ContentSource.TORBOX,
                sourceId = sourceType.sourceId(torrent.id),
                fileSize = audioFiles.sumOf { it.size ?: 0L },
                remoteUrl = null,
                torBoxTorrentId = torrent.id,
                torBoxFileId = null,
                torBoxAudioParts = TorBoxAudioParts.encode(parts),
            )
        }

        return mappedItems + nonGroupedFiles.map { file ->
            // Providers sometimes put the containing directory in the displayed name.
            // Use the leaf so folder labels do not become part of inferred metadata.
            val fileBase = stripExt(file.name.substringAfterLast('/').substringAfterLast('\\'))
            val (fileTitle, fileAuthor) = parseTitleAuthor(fileBase)

            LibraryItemEntity(
                title = fileTitle,
                author = fileAuthor,
                description = "",
                mediaType = inferMediaType(file.name),
                format = inferFormat(file.name),
                source = ContentSource.TORBOX,
                sourceId = sourceType.sourceId(torrent.id, file.id),
                fileSize = file.size ?: 0L,
                remoteUrl = null,
                torBoxTorrentId = torrent.id,
                torBoxFileId = file.id,
            )
        }
    }

    private fun stripExt(name: String): String {
        val allExts = AUDIO_EXTS + EBOOK_EXTS + VIDEO_EXTS
        var result = name
        for (ext in allExts) {
            result = result.removeSuffix(ext)
        }
        return result.trim()
    }

    private fun isAudioFile(name: String): Boolean {
        val lower = name.lowercase()
        return AUDIO_EXTS.any { lower.endsWith(it) }
    }

    private fun parseTitleAuthor(name: String): Pair<String, String> {
        val cleanName = name.substringAfterLast('/').substringAfterLast('\\').trim()
        val byMatch = Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(cleanName)
        if (byMatch != null) {
            return byMatch.destructured.let { (t, a) -> t.trim() to a.trim() }
        }
        // Require whitespace around a hyphen: this preserves titles such as
        // "looking-glass". En/em dashes are accepted in the same form.
        val dashMatch = Regex("""^(.+?)\s+[–—-]\s+(.+)$""")
            .find(cleanName)
        if (dashMatch != null) {
            val (left, right) = dashMatch.destructured.let { (t, a) -> t.trim() to a.trim() }
            // Inbox names are occasionally author-first. Reverse only when the
            // left side looks like a two-word personal name and the title is
            // clearly longer; this avoids guessing for ordinary title-first names.
            val leftWords = left.split(Regex("\\s+")).filter(String::isNotBlank)
            val rightWords = right.split(Regex("\\s+")).filter(String::isNotBlank)
            val looksLikePerson = leftWords.size in 2..3 && leftWords.all {
                it.firstOrNull()?.isUpperCase() == true && it.any(Char::isLetter)
            }
            val rightLooksLikePerson = rightWords.size in 2..3 && rightWords.all {
                it.firstOrNull()?.isUpperCase() == true && it.any(Char::isLetter)
            }
            val leftIsAllCaps = left.any(Char::isLetter) && left.filter(Char::isLetter).all(Char::isUpperCase)
            if (looksLikePerson && !leftIsAllCaps && !rightLooksLikePerson && rightWords.size > leftWords.size) {
                return right to left
            }
            return left to right
        }
        return cleanName to "Unknown"
    }

    private fun inferMediaType(filename: String): MediaType {
        val lower = filename.lowercase()
        return if (lower.endsWith(".mp3") || lower.endsWith(".m4b") ||
            lower.endsWith(".m4a") || lower.endsWith(".aac") ||
            lower.endsWith(".ogg") || lower.endsWith(".wav") ||
            lower.endsWith(".flac")
        ) MediaType.AUDIOBOOK else MediaType.EBOOK
    }

    private fun inferFormat(filename: String): MediaFormat = when {
        filename.endsWith(".epub", ignoreCase = true) -> MediaFormat.EPUB
        filename.endsWith(".pdf", ignoreCase = true) -> MediaFormat.PDF
        filename.endsWith(".mobi", ignoreCase = true) -> MediaFormat.MOBI
        filename.endsWith(".azw3", ignoreCase = true) -> MediaFormat.AZW3
        filename.endsWith(".mp3", ignoreCase = true) -> MediaFormat.MP3
        filename.endsWith(".m4b", ignoreCase = true) -> MediaFormat.M4B
        filename.endsWith(".m4a", ignoreCase = true) -> MediaFormat.M4A
        filename.endsWith(".aac", ignoreCase = true) -> MediaFormat.AAC
        filename.endsWith(".ogg", ignoreCase = true) -> MediaFormat.OGG
        filename.endsWith(".flac", ignoreCase = true) -> MediaFormat.FLAC
        else -> MediaFormat.UNKNOWN
    }

    private fun <T> Response<T>.bodyOrThrow(action: String): T {
        if (isSuccessful) {
            return body() ?: throw Exception("$action failed: empty TorBox response")
        }

        val rawError = errorBody()?.stringSafely()
        throw Exception(buildHttpErrorMessage(action, code(), rawError))
    }

    private fun buildHttpErrorMessage(action: String, code: Int, rawError: String?): String {
        val torBoxError = rawError?.parseTorBoxErrorMessage()?.let(SensitiveDataRedactor::redactMessage)
        return buildString {
            append("$action failed (HTTP $code)")
            when {
                !torBoxError.isNullOrBlank() -> append(". TorBox says: $torBoxError")
                !rawError.isNullOrBlank() -> append(
                    ". TorBox response: ${SensitiveDataRedactor.redactMessage(rawError.take(500))}",
                )
                else -> append(". TorBox did not return an error body.")
            }
        }
    }

    private fun torBoxMessage(detail: String?, error: String?, fallback: String): String =
        listOf(detail, error)
            .firstOrNull { !it.isNullOrBlank() }
            ?.let(SensitiveDataRedactor::redactMessage)
            ?: fallback

    private fun ResponseBody.stringSafely(): String? =
        runCatching { string() }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun String.parseTorBoxErrorMessage(): String? =
        runCatching {
            val obj = Json.parseToJsonElement(this).jsonObject
            obj.stringField("detail") ?: obj.stringField("error") ?: obj.stringField("message")
        }.getOrNull()

    private fun JsonObject.stringField(name: String): String? =
        this[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
}

data class TorBoxDownloadableFile(
    val id: Int,
    val name: String,
    val path: String? = null,
    val size: Long = 0L,
    val mediaType: MediaType,
    val format: MediaFormat,
    val downloadUrl: String? = null,
)

sealed interface TorBoxReadiness {
    data class Ready(val files: List<TorBoxDownloadableFile>) : TorBoxReadiness
    data class Waiting(val status: String) : TorBoxReadiness
    data class Failed(val reason: String) : TorBoxReadiness
}

data class TorBoxDownloadUrlResolution(
    val url: String,
    val requestError: String? = null,
)

data class TorBoxCreateResult(
    val sourceType: TorBoxSourceType = TorBoxSourceType.TORRENT,
    val torrentId: Int? = null,
    val hash: String? = null,
    val detail: String? = null,
)

enum class TorBoxSourceType(
    val label: String,
    private val idNamespace: String,
    val queueType: String,
) {
    TORRENT("Torrent", "torrent", "torrent"),
    USENET("Usenet", "usenet", "usenet"),
    WEBDL("WebDL", "webdl", "webdl");

    fun sourceId(itemId: Int, fileId: Int? = null): String =
        if (this == TORRENT) {
            if (fileId == null) itemId.toString() else "${itemId}_$fileId"
        } else {
            listOfNotNull("torbox", idNamespace, itemId.toString(), fileId?.toString())
                .joinToString(":")
        }

    companion object {
        fun fromSourceId(sourceId: String): TorBoxSourceType =
            when {
                sourceId.startsWith("torbox:usenet:") -> USENET
                sourceId.startsWith("torbox:webdl:") -> WEBDL
                else -> TORRENT
            }
    }
}

data class TorBoxRemoteItem(
    val sourceType: TorBoxSourceType,
    val item: TorBoxTorrent,
) {
    val id: Int get() = item.id
    val name: String get() = item.name
    val size: Long? get() = item.size
    val displaySource: String get() = sourceType.label
}

data class TorBoxQueuedRemoteItem(
    val sourceType: TorBoxSourceType,
    val item: TorBoxQueuedTorrent,
) {
    val id: Int? get() = item.id
    val name: String? get() = item.name
    val hash: String? get() = item.hash
    val displaySource: String get() = sourceType.label
}
