@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)

package com.forgeandfable.data.repository

import com.forgeandfable.domain.model.MediaFormat
import kotlinx.serialization.Serializable
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class DebridAudioPart(
    val id: Int,
    val displayName: String,
    val path: String? = null,
    val size: Long = 0L,
    val format: MediaFormat = MediaFormat.UNKNOWN,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val downloadUrl: String? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val localPath: String? = null,
    val provider: DebridAudioProvider = DebridAudioProvider.TORBOX,
)

@Serializable
enum class DebridAudioProvider {
    TORBOX,
    REAL_DEBRID,
}

typealias TorBoxAudioPart = DebridAudioPart

object DebridAudioParts {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(parts: List<DebridAudioPart>): String =
        // Provider/CDN URLs are response data, not durable identity. They expire and may
        // contain signed query credentials, so never write them to Room or backup strings.
        json.encodeToString(
            parts.sortedWith(partComparator).map { it.copy(downloadUrl = null) },
        )

    fun decode(raw: String?): List<DebridAudioPart> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(DebridAudioPart.serializer()), raw)
                .sortedWith(partComparator)
        }.getOrDefault(emptyList())
    }

    fun encodeLocalPaths(paths: List<String>): String =
        json.encodeToString(paths.filter { it.isNotBlank() })

    fun decodeLocalPaths(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(String.serializer()), raw)
                .filter { it.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    /** Encode a list of per-part durations (ms) parallel to [encodeLocalPaths]. */
    fun encodeLocalDurations(durationsMs: List<Long>): String =
        json.encodeToString(durationsMs)

    fun decodeLocalDurations(raw: String?): List<Long> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(Long.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    val partComparator: Comparator<DebridAudioPart> =
        compareBy<DebridAudioPart> { naturalSortKey(it.path ?: it.displayName) }
            .thenBy { it.id }

    fun naturalSortKey(value: String): String =
        buildString {
            Regex("""\d+|\D+""").findAll(value.lowercase()).forEach { match ->
                val token = match.value
                append(
                    token.toLongOrNull()
                        ?.toString()
                        ?.padStart(12, '0')
                        ?: token,
                )
                append('\u0000')
            }
        }
}

object TorBoxAudioParts {
    fun encode(parts: List<TorBoxAudioPart>): String =
        DebridAudioParts.encode(parts)

    fun decode(raw: String?): List<TorBoxAudioPart> =
        DebridAudioParts.decode(raw)

    fun encodeLocalPaths(paths: List<String>): String =
        DebridAudioParts.encodeLocalPaths(paths)

    fun decodeLocalPaths(raw: String?): List<String> =
        DebridAudioParts.decodeLocalPaths(raw)

    fun encodeLocalDurations(durationsMs: List<Long>): String =
        DebridAudioParts.encodeLocalDurations(durationsMs)

    fun decodeLocalDurations(raw: String?): List<Long> =
        DebridAudioParts.decodeLocalDurations(raw)

    val partComparator: Comparator<TorBoxAudioPart> =
        DebridAudioParts.partComparator

    fun naturalSortKey(value: String): String =
        DebridAudioParts.naturalSortKey(value)
}
