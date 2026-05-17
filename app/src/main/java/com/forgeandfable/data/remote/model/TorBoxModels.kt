package com.forgeandfable.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ─── TorBox Search ───────────────────────────────────────────────

@Serializable
data class TorBoxSearchRequest(
    val query: String,
    val type: String = "all",          // book, audiobook, all
    val page: Int = 1,
    @SerialName("per_page")
    val perPage: Int = 20,
)

@Serializable
data class TorBoxSearchResponse(
    val success: Boolean,
    val data: List<TorBoxSearchResult>? = null,
    val error: String? = null,
)

@Serializable
data class TorBoxSearchResult(
    val id: String,
    val title: String,
    val author: String? = null,
    val description: String? = null,
    @SerialName("cover_url")
    val coverUrl: String? = null,
    @SerialName("media_type")
    val mediaType: String? = null,       // "audiobook" | "ebook"
    val format: String? = null,           // "epub", "pdf", "mp3", "m4b"
    @SerialName("file_size")
    val fileSize: Long? = null,
    @SerialName("duration_ms")
    val durationMs: Long? = null,
    @SerialName("page_count")
    val pageCount: Int? = null,
)

// ─── TorBox Cache Check ──────────────────────────────────────────

@Serializable
data class TorBoxCacheRequest(
    val hash: String,                     // torrent / file hash
)

@Serializable
data class TorBoxCacheResponse(
    val success: Boolean,
    val data: TorBoxCacheData? = null,
    val error: String? = null,
)

@Serializable
data class TorBoxCacheData(
    val hash: String,
    val cached: Boolean,
    @SerialName("download_url")
    val downloadUrl: String? = null,
    @SerialName("expires_at")
    val expiresAt: String? = null,
)

// ─── TorBox Direct Download ──────────────────────────────────────

@Serializable
data class TorBoxDownloadRequest(
    val url: String,                       // magnet / web URL
    val type: String = "direct",
)

@Serializable
data class TorBoxDownloadResponse(
    val success: Boolean,
    val data: TorBoxDownloadData? = null,
    val error: String? = null,
)

@Serializable
data class TorBoxDownloadData(
    @SerialName("download_id")
    val downloadId: String,
    val url: String,
    @SerialName("direct_download_url")
    val directDownloadUrl: String? = null,
    val filename: String? = null,
    val size: Long? = null,
    val status: String? = null,            // "downloading", "ready", "error"
)

// ─── Generic TorBox Error Response ──────────────────────────────

@Serializable
data class TorBoxErrorResponse(
    val success: Boolean = false,
    val error: String? = null,
    val detail: String? = null,
)
