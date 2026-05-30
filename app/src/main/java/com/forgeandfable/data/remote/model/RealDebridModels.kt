package com.forgeandfable.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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
    @SerialName("mimeType")
    val mimeType: String? = null,
    val filesize: Long? = null,
    val link: String? = null,
    val download: String? = null,
)
