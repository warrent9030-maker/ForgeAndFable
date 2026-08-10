package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.RealDebridApi
import com.forgeandfable.data.remote.model.RealDebridTorrent
import com.forgeandfable.data.remote.model.RealDebridTorrentFile
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ResponseBody
import retrofit2.Response

class RealDebridRepository(
    private val realDebridApi: RealDebridApi,
) {
    suspend fun checkAuth(apiKey: String): Result<Boolean> = runCatching {
        val trimmedKey = apiKey.trim()
        if (trimmedKey.isBlank()) {
            throw IllegalArgumentException("API token is required")
        }
        val response = realDebridApi.getUser("Bearer $trimmedKey")
        when {
            response.isSuccessful -> true
            response.code() == 401 || response.code() == 403 -> false
            else -> throw Exception(buildHttpErrorMessage("Auth check", response.code(), response.errorBody().stringSafely()))
        }
    }

    suspend fun fetchTorrents(): Result<List<RealDebridTorrent>> = runCatching {
        realDebridApi.torrents().bodyOrThrow("Fetch torrents")
    }

    suspend fun fetchTorrent(id: String): Result<RealDebridTorrent?> = runCatching {
        realDebridApi.torrentInfo(id).bodyOrThrow("Fetch torrent")
    }

    suspend fun addMagnet(magnet: String): Result<RealDebridCreateResult> = runCatching {
        if (magnet.isBlank()) throw IllegalArgumentException("Magnet link is required")
        val response = realDebridApi.addMagnet(magnet).bodyOrThrow("Add magnet")
        RealDebridCreateResult(
            torrentId = response.id,
            uri = response.uri,
            hash = TorBoxRepository.extractInfoHash(magnet),
        )
    }

    suspend fun selectFiles(torrentId: String, files: String): Result<Unit> = runCatching {
        realDebridApi.selectFiles(torrentId, files).bodyOrThrow("Select files")
        Unit
    }

    suspend fun resolveDownloadUrl(
        torrentId: String,
        fileId: Int? = null,
    ): Result<RealDebridDownloadUrlResolution> = runCatching {
        val torrent = realDebridApi.torrentInfo(torrentId).bodyOrThrow("Fetch torrent")
        val candidates = listDownloadableFiles(torrent)
        val selected = fileId?.let { id -> candidates.firstOrNull { it.id == id } }
            ?: candidates.singleOrNull()
            ?: candidates.firstOrNull()
            ?: throw Exception("Real-Debrid is ready but no book/audio files were found.")

        if (selected.linkIndex != null) {
            val link = torrent.links.getOrNull(selected.linkIndex)
                ?: throw Exception("Real-Debrid did not return a link for ${selected.name}")
            val unrestricted = unrestrict(link).getOrThrow()
            unrestricted.copy(file = selected)
        } else {
            selectFiles(torrentId, selected.id.toString()).getOrThrow()
            val refreshed = realDebridApi.torrentInfo(torrentId).bodyOrThrow("Fetch torrent")
            val refreshedLinks = refreshed.links
            val refreshedFile = listDownloadableFiles(refreshed).firstOrNull { it.id == selected.id } ?: selected
            val link = refreshedLinks.getOrNull(refreshedFile.linkIndex ?: 0)
                ?: refreshedLinks.firstOrNull()
                ?: throw Exception("Real-Debrid did not return a download link yet.")
            val unrestricted = unrestrict(link).getOrThrow()
            unrestricted.copy(file = refreshedFile)
        }
    }

    suspend fun resolveGroupedAudioDownloadUrls(
        torrentId: String,
        files: List<RealDebridDownloadableFile>,
    ): Result<List<RealDebridDownloadUrlResolution>> = runCatching {
        // Preserve caller order (do not re-sort by synthetic/natural names).
        val audioFiles = files.filter { file -> file.mediaType == MediaType.AUDIOBOOK }
        if (audioFiles.size < 2) {
            throw IllegalArgumentException("Grouped Real-Debrid audio requires at least two audio files.")
        }

        selectFiles(torrentId, audioFiles.joinToString(",") { it.id.toString() }).getOrThrow()
        val refreshed = realDebridApi.torrentInfo(torrentId).bodyOrThrow("Fetch torrent")
        val refreshedById = listDownloadableFiles(refreshed).associateBy { it.id }
        val links = refreshed.links
        if (links.isEmpty()) {
            throw Exception("Real-Debrid did not return download links yet.")
        }

        audioFiles.mapIndexed { index, requested ->
            val refreshedFile = refreshedById[requested.id] ?: requested
            val link = refreshedFile.linkIndex
                ?.let { links.getOrNull(it) }
                ?: links.getOrNull(index)
                ?: throw Exception("Real-Debrid did not return a link for ${refreshedFile.name}")
            unrestrict(link).getOrThrow().copy(file = refreshedFile)
        }
    }

    /** Resolve a fresh provider/CDN URL for one missing part of a grouped audiobook. */
    suspend fun resolveGroupedAudioDownloadUrl(
        torrentId: String,
        file: RealDebridDownloadableFile,
    ): Result<RealDebridDownloadUrlResolution> = runCatching {
        val torrent = realDebridApi.torrentInfo(torrentId).bodyOrThrow("Fetch torrent")
        val refreshedFile = listDownloadableFiles(torrent).firstOrNull { it.id == file.id }
            ?: file
        val existingLink = refreshedFile.linkIndex?.let { torrent.links.getOrNull(it) }
        val link = existingLink ?: run {
            selectFiles(torrentId, file.id.toString()).getOrThrow()
            val refreshed = realDebridApi.torrentInfo(torrentId).bodyOrThrow("Fetch torrent")
            val selected = listDownloadableFiles(refreshed).firstOrNull { it.id == file.id }
                ?: refreshedFile
            selected.linkIndex?.let { refreshed.links.getOrNull(it) }
                ?: refreshed.links.firstOrNull()
                ?: throw Exception("Real-Debrid did not return a link for ${file.name}")
        }
        unrestrict(link).getOrThrow().copy(file = refreshedFile)
    }

    suspend fun unrestrict(link: String): Result<RealDebridDownloadUrlResolution> = runCatching {
        val response = realDebridApi.unrestrictLink(link).bodyOrThrow("Unrestrict link")
        val download = response.download?.takeIf { it.isNotBlank() }
            ?: response.link?.takeIf { it.isNotBlank() }
            ?: throw Exception("Real-Debrid did not return a download URL.")
        RealDebridDownloadUrlResolution(
            downloadUrl = download,
            fileName = response.filename,
            fileSize = response.filesize,
        )
    }

    fun listDownloadableFiles(torrent: RealDebridTorrent): List<RealDebridDownloadableFile> {
        // Real-Debrid returns one entry in `links` per *selected* file (selected == 1),
        // in file-array order. Map each selected file id to its link index so links stay
        // aligned even when allowed-but-unselected files are interleaved with selected ones.
        // When RD omits selection info, fall back to the legacy positional mapping.
        val linkIndexBySelectedFileId: Map<Int, Int> = torrent.files
            .filter { it.selected == 1 }
            .mapIndexedNotNull { index, file ->
                index.takeIf { it < torrent.links.size }?.let { file.id to it }
            }
            .toMap()
        val hasSelectionInfo = torrent.files.any { it.selected == 1 }

        val selectedFiles = torrent.files
            .filter { file -> isAllowedFile(file.displayName) }
            .filterNot { file -> isJunkFile(file.displayName) }
            .ifEmpty {
                torrent.files.filter { file -> isAllowedFile(file.displayName) }
            }
        return selectedFiles.mapIndexed { index, file ->
            RealDebridDownloadableFile(
                id = file.id,
                name = file.displayName,
                path = file.path,
                size = file.bytes ?: 0L,
                mediaType = inferMediaType(file.displayName),
                format = inferFormat(file.displayName),
                linkIndex = linkIndexBySelectedFileId[file.id]
                    ?: index.takeIf { !hasSelectionInfo && index < torrent.links.size },
            )
        }
    }

    fun readiness(torrent: RealDebridTorrent): RealDebridReadiness {
        val files = listDownloadableFiles(torrent)
        val status = torrent.status.orEmpty()
        return when {
            files.isNotEmpty() && torrent.links.isNotEmpty() -> RealDebridReadiness.Ready(files)
            status.contains("downloaded", ignoreCase = true) && files.isNotEmpty() -> RealDebridReadiness.Ready(files)
            status.contains("error", ignoreCase = true) ||
                status.contains("dead", ignoreCase = true) ||
                status.contains("virus", ignoreCase = true) -> RealDebridReadiness.Failed(status)
            else -> RealDebridReadiness.Waiting(status.ifBlank { "Waiting for Real-Debrid" })
        }
    }

    fun mapRemoteTorrentToItems(torrent: RealDebridTorrent): List<LibraryItemEntity> {
        val files = listDownloadableFiles(torrent)
        if (files.isEmpty()) {
            val filename = torrent.filename.orEmpty().ifBlank { torrent.id }
            val (title, author) = parseTitleAuthor(stripExt(filename))
            return listOf(
                LibraryItemEntity(
                    title = title,
                    author = author,
                    mediaType = inferMediaType(filename),
                    format = inferFormat(filename),
                    source = ContentSource.REAL_DEBRID,
                    sourceId = RealDebridSourceIdentity.torrentSourceId(torrent.id),
                    fileSize = torrent.bytes ?: 0L,
                    remoteUrl = null,
                    realDebridTorrentId = torrent.id,
                    downloadStatus = if (torrent.links.isNotEmpty()) DownloadStatus.READY else DownloadStatus.WAITING,
                ),
            )
        }

        val audioFiles = files.audioParts()
        val mappedItems = mutableListOf<LibraryItemEntity>()
        if (audioFiles.size >= 2) {
            val filename = torrent.filename.orEmpty().ifBlank { torrent.id }
            val (title, author) = parseTitleAuthor(stripExt(filename))
            val formats = audioFiles.map { file -> file.format }.distinct()
            val parts = audioFiles.map { file ->
                DebridAudioPart(
                    id = file.id,
                    displayName = file.name,
                    path = file.path,
                    size = file.size,
                    format = file.format,
                    downloadUrl = null,
                    provider = DebridAudioProvider.REAL_DEBRID,
                )
            }.sortedWith(DebridAudioParts.partComparator)
            mappedItems += LibraryItemEntity(
                title = title,
                author = author,
                mediaType = MediaType.AUDIOBOOK,
                format = formats.singleOrNull() ?: MediaFormat.UNKNOWN,
                source = ContentSource.REAL_DEBRID,
                sourceId = RealDebridSourceIdentity.torrentSourceId(torrent.id),
                fileSize = audioFiles.sumOf { it.size },
                remoteUrl = null,
                realDebridTorrentId = torrent.id,
                realDebridFileId = null,
                torBoxAudioParts = DebridAudioParts.encode(parts),
                downloadStatus = if (torrent.links.isNotEmpty()) DownloadStatus.READY else DownloadStatus.WAITING,
            )
        }

        val nonGroupedFiles = if (audioFiles.size >= 2) {
            files.filterNot { file -> audioFiles.any { audio -> audio.id == file.id } }
        } else {
            files
        }

        return mappedItems + nonGroupedFiles.map { file ->
            val (title, author) = parseTitleAuthor(stripExt(file.name))
            LibraryItemEntity(
                title = title,
                author = author,
                mediaType = file.mediaType,
                format = file.format,
                source = ContentSource.REAL_DEBRID,
                sourceId = RealDebridSourceIdentity.fileSourceId(torrent.id, file.id),
                fileSize = file.size,
                remoteUrl = null,
                realDebridTorrentId = torrent.id,
                realDebridFileId = file.id,
                downloadStatus = if (torrent.links.isNotEmpty()) DownloadStatus.READY else DownloadStatus.WAITING,
            )
        }
    }

    private fun List<RealDebridDownloadableFile>.audioParts(): List<RealDebridDownloadableFile> =
        filter { file -> file.mediaType == MediaType.AUDIOBOOK }
            .sortedWith(
                compareBy<RealDebridDownloadableFile> { DebridAudioParts.naturalSortKey(it.path ?: it.name) }
                    .thenBy { it.id },
            )

    private fun <T> Response<T>.bodyOrThrow(action: String): T {
        if (isSuccessful) return body() ?: throw Exception("$action failed: empty Real-Debrid response")
        throw Exception(buildHttpErrorMessage(action, code(), errorBody().stringSafely()))
    }

    private fun buildHttpErrorMessage(action: String, code: Int, rawError: String?): String {
        val parsed = rawError?.parseRealDebridError()?.let(SensitiveDataRedactor::redactMessage)
        return buildString {
            append("$action failed (HTTP $code)")
            when {
                !parsed.isNullOrBlank() -> append(". Real-Debrid says: $parsed")
                !rawError.isNullOrBlank() -> append(
                    ". Real-Debrid response: ${SensitiveDataRedactor.redactMessage(rawError.take(500))}",
                )
                else -> append(". Real-Debrid did not return an error body.")
            }
        }
    }

    private fun ResponseBody?.stringSafely(): String? =
        this?.let { runCatching { it.string() }.getOrNull()?.takeIf { body -> body.isNotBlank() } }

    private fun String.parseRealDebridError(): String? =
        runCatching {
            val obj = Json.parseToJsonElement(this).jsonObject
            obj.stringField("error") ?: obj.stringField("message")
        }.getOrNull()

    private fun JsonObject.stringField(name: String): String? =
        this[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    companion object {
        private val AUDIO_EXTS = setOf(".m4b", ".mp3", ".m4a", ".aac", ".ogg", ".opus", ".flac")
        private val EBOOK_EXTS = setOf(".epub", ".pdf", ".mobi", ".azw3")
        private val JUNK_EXTS = setOf(".jpg", ".jpeg", ".png", ".gif", ".nfo", ".txt", ".cue", ".m3u", ".pls")

        fun isAllowedFile(name: String): Boolean {
            val lower = name.lowercase()
            return AUDIO_EXTS.any { lower.endsWith(it) } || EBOOK_EXTS.any { lower.endsWith(it) }
        }

        fun isJunkFile(name: String): Boolean {
            val lower = name.lowercase()
            return lower.contains("sample") || JUNK_EXTS.any { lower.endsWith(it) }
        }

        fun stripExt(name: String): String {
            var result = name.substringAfterLast("/")
            (AUDIO_EXTS + EBOOK_EXTS).forEach { ext ->
                result = result.removeSuffix(ext).removeSuffix(ext.uppercase())
            }
            return result.trim()
        }

        fun inferMediaType(filename: String): MediaType {
            val lower = filename.lowercase()
            return if (AUDIO_EXTS.any { lower.endsWith(it) }) MediaType.AUDIOBOOK else MediaType.EBOOK
        }

        fun inferFormat(filename: String): MediaFormat = when {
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

        fun parseTitleAuthor(name: String): Pair<String, String> {
            val clean = name.trim()
            Regex("""^(.+?)\s+by\s+(.+)$""", RegexOption.IGNORE_CASE).find(clean)?.let {
                return it.groupValues[1].trim() to it.groupValues[2].trim()
            }
            Regex("""^(.+?)\s*[–—-]\s*(.+)$""").find(clean)?.let {
                return it.groupValues[1].trim() to it.groupValues[2].trim()
            }
            return clean to "Unknown"
        }
    }
}

private val RealDebridTorrentFile.displayName: String
    get() = path?.substringAfterLast("/")?.takeIf { it.isNotBlank() } ?: "file-$id"

data class RealDebridCreateResult(
    val torrentId: String,
    val uri: String? = null,
    val hash: String? = null,
)

data class RealDebridDownloadableFile(
    val id: Int,
    val name: String,
    val path: String? = null,
    val size: Long = 0L,
    val mediaType: MediaType,
    val format: MediaFormat,
    val linkIndex: Int? = null,
)

data class RealDebridDownloadUrlResolution(
    val downloadUrl: String,
    val fileName: String? = null,
    val fileSize: Long? = null,
    val file: RealDebridDownloadableFile? = null,
)

sealed interface RealDebridReadiness {
    data class Ready(val files: List<RealDebridDownloadableFile>) : RealDebridReadiness
    data class Waiting(val status: String) : RealDebridReadiness
    data class Failed(val reason: String) : RealDebridReadiness
}

data class RealDebridRemoteItem(
    val item: RealDebridTorrent,
) {
    val id: String get() = item.id
    val name: String get() = item.filename ?: item.id
    val size: Long? get() = item.bytes
}
