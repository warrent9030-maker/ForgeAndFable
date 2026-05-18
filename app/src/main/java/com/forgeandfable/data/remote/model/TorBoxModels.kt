package com.forgeandfable.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ─── TorBox My List (torrents/mylist) ──────────────────────────

@Serializable
data class TorBoxMyListResponse(
    val success: Boolean,
    val data: List<TorBoxTorrent>? = null,
    val detail: String? = null,
)

@Serializable
data class TorBoxTorrent(
    val id: Int,
    val name: String,
    val hash: String? = null,
    val size: Long? = null,
    @SerialName("magnet")
    val magnet: String? = null,
    val status: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
    @SerialName("updated_at")
    val updatedAt: String? = null,
    val files: List<TorBoxFile>? = null,
    @SerialName("download_present")
    val downloadPresent: Boolean? = null,
    @SerialName("download_url")
    val downloadUrl: String? = null,
    @SerialName("seeders")
    val seeders: Int? = null,
    @SerialName("leechers")
    val leechers: Int? = null,
)

@Serializable
data class TorBoxFile(
    val id: Int,
    val name: String,
    val path: String? = null,
    val size: Long? = null,
    @SerialName("mime_type")
    val mimeType: String? = null,
    @SerialName("md5")
    val md5: String? = null,
    @SerialName("download_url")
    val downloadUrl: String? = null,
)

// ─── TorBox Cache Check ──────────────────────────────────────────

@Serializable
data class TorBoxCacheResponse(
    val success: Boolean,
    val data: TorBoxCacheData? = null,
    val detail: String? = null,
)

@Serializable
data class TorBoxCacheData(
    val hash: String? = null,
    val cached: Boolean = false,
    @SerialName("download_url")
    val downloadUrl: String? = null,
    @SerialName("expires_at")
    val expiresAt: String? = null,
)

// ─── TorBox Download Request ────────────────────────────────────

@Serializable
data class TorBoxDownloadResponse(
    val success: Boolean,
    val data: TorBoxDownloadData? = null,
    val detail: String? = null,
)

@Serializable
data class TorBoxDownloadData(
    val url: String? = null,
    val filename: String? = null,
    val size: Long? = null,
    val status: String? = null,
    @SerialName("torrent_id")
    val torrentId: Int? = null,
    val hash: String? = null,
    val name: String? = null,
)
