package com.forgeandfable.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.descriptors.element
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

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

@Serializable
data class TorBoxQueuedResponse(
    val success: Boolean,
    val data: List<TorBoxQueuedTorrent>? = null,
    val detail: String? = null,
)

@Serializable
data class TorBoxQueuedTorrent(
    val id: Int? = null,
    val name: String? = null,
    val hash: String? = null,
    @SerialName("magnet")
    val magnet: String? = null,
    val status: String? = null,
    @SerialName("created_at")
    val createdAt: String? = null,
)

// ─── TorBox Cache Check ──────────────────────────────────────────

@Serializable
data class TorBoxCacheResponse(
    val success: Boolean,
    /** TorBox returns this as either a normal object or a hash-keyed object. */
    val data: JsonElement? = null,
    val detail: String? = null,
)

/** Interprets both generations of TorBox's cache-check response. */
fun TorBoxCacheResponse.isCachedFor(hash: String): Boolean {
    fun JsonObject.booleanField(name: String): Boolean? =
        (this[name] as? JsonPrimitive)?.booleanOrNull

    val objectData = data as? JsonObject
    if (objectData != null) {
        objectData.booleanField("cached")?.let { return it }
        val requested = objectData.entries.firstOrNull { it.key.equals(hash, ignoreCase = true) }?.value
        return when (requested) {
            null, JsonNull -> false
            is JsonPrimitive -> requested.booleanOrNull
                ?: requested.contentOrNull.equals("cached", true)
            is JsonObject -> if ("cached" in requested) requested.booleanField("cached") == true else true
            else -> false
        }
    }
    val arrayData = data as? JsonArray ?: return (data as? JsonPrimitive)?.booleanOrNull == true
    return arrayData.any { element ->
        val item = element as? JsonObject ?: return@any false
        val itemHash = (item["hash"] as? JsonPrimitive)?.contentOrNull
        if (!itemHash.equals(hash, ignoreCase = true)) return@any false
        if ("cached" in item) item.booleanField("cached") == true else true
    }
}

// ─── TorBox Download Request ────────────────────────────────────

@Serializable(with = TorBoxDownloadResponseSerializer::class)
data class TorBoxDownloadResponse(
    val success: Boolean,
    val data: TorBoxDownloadData? = null,
    val detail: String? = null,
    val error: String? = null,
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

// ─── TorBox Create Torrent ──────────────────────────────────────

@Serializable(with = TorBoxCreateTorrentResponseSerializer::class)
data class TorBoxCreateTorrentResponse(
    val success: Boolean,
    val data: TorBoxCreateTorrentData? = null,
    val detail: String? = null,
    val error: String? = null,
)

@Serializable
data class TorBoxCreateTorrentData(
    @SerialName("torrent_id")
    val torrentId: Int? = null,
    @SerialName("usenet_id")
    val usenetId: Int? = null,
    @SerialName("web_id")
    val webId: Int? = null,
    @SerialName("webdl_id")
    val webDlId: Int? = null,
    val id: Int? = null,
    val hash: String? = null,
    @SerialName("auth_id")
    val authId: String? = null,
    @SerialName("webdownload_id")
    val webDownloadId: Int? = null,
)

val TorBoxCreateTorrentData.resolvedTorrentId: Int?
    get() = torrentId ?: id

val TorBoxCreateTorrentData.resolvedItemId: Int?
    get() = torrentId ?: usenetId ?: webId ?: webDlId ?: webDownloadId ?: id

private object TorBoxDownloadResponseSerializer : KSerializer<TorBoxDownloadResponse> {
    override val descriptor = buildClassSerialDescriptor("TorBoxDownloadResponse") {
        element<Boolean>("success")
        element("data", TorBoxDownloadData.serializer().descriptor, isOptional = true)
        element<String>("detail", isOptional = true)
        element<String>("error", isOptional = true)
    }

    override fun deserialize(decoder: Decoder): TorBoxDownloadResponse {
        val input = decoder as? JsonDecoder
            ?: throw SerializationException("TorBoxDownloadResponse can only be decoded from JSON")
        val obj = input.decodeJsonElement().jsonObject
        val success = obj["success"]?.jsonPrimitive?.booleanOrNull ?: false
        val detail = obj["detail"]?.jsonPrimitive?.contentOrNull
        val error = obj["error"]?.jsonPrimitive?.contentOrNull
        val data = obj["data"]?.let { element ->
            when (element) {
                JsonNull -> null
                is JsonObject -> input.json.decodeFromJsonElement<TorBoxDownloadData>(element)
                is JsonPrimitive -> element.contentOrNull
                    ?.takeIf { it.isNotBlank() }
                    ?.let { TorBoxDownloadData(url = it) }
                else -> null
            }
        }
        return TorBoxDownloadResponse(
            success = success,
            data = data,
            detail = detail,
            error = error,
        )
    }

    override fun serialize(encoder: Encoder, value: TorBoxDownloadResponse) {
        throw SerializationException("TorBoxDownloadResponse serialization is not supported")
    }
}

private object TorBoxCreateTorrentResponseSerializer : KSerializer<TorBoxCreateTorrentResponse> {
    override val descriptor = buildClassSerialDescriptor("TorBoxCreateTorrentResponse") {
        element<Boolean>("success")
        element("data", TorBoxCreateTorrentData.serializer().descriptor, isOptional = true)
        element<String>("detail", isOptional = true)
        element<String>("error", isOptional = true)
    }

    override fun deserialize(decoder: Decoder): TorBoxCreateTorrentResponse {
        val input = decoder as? JsonDecoder
            ?: throw SerializationException("TorBoxCreateTorrentResponse can only be decoded from JSON")
        val obj = input.decodeJsonElement().jsonObject
        val success = obj["success"]?.jsonPrimitive?.booleanOrNull ?: false
        val detail = obj["detail"]?.jsonPrimitive?.contentOrNull
        val error = obj["error"]?.jsonPrimitive?.contentOrNull
        val topLevelId = obj.firstCreateId()
        val data = obj["data"]?.toCreateTorrentData(input) ?: topLevelId?.let {
            TorBoxCreateTorrentData(id = it)
        }
        return TorBoxCreateTorrentResponse(
            success = success,
            data = data,
            detail = detail,
            error = error,
        )
    }

    override fun serialize(encoder: Encoder, value: TorBoxCreateTorrentResponse) {
        throw SerializationException("TorBoxCreateTorrentResponse serialization is not supported")
    }

    private fun JsonElement.toCreateTorrentData(input: JsonDecoder): TorBoxCreateTorrentData? =
        when (this) {
            JsonNull -> null
            is JsonObject -> {
                val decoded = input.json.decodeFromJsonElement<TorBoxCreateTorrentData>(this)
                if (decoded.resolvedItemId != null) {
                    decoded
                } else {
                    firstCreateId()?.let { TorBoxCreateTorrentData(id = it) }
                }
            }
            is JsonPrimitive -> intOrNull?.let { TorBoxCreateTorrentData(torrentId = it) }
            else -> null
        }

    private fun JsonObject.firstInt(name: String): Int? =
        this[name]?.jsonPrimitive?.intOrNull

    private fun JsonObject.firstCreateId(): Int? =
        firstInt("torrent_id")
            ?: firstInt("usenet_id")
            ?: firstInt("web_id")
            ?: firstInt("webdl_id")
            ?: firstInt("webdownload_id")
            ?: firstInt("id")
}
