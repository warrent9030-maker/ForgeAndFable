package com.forgeandfable.data.repository

import com.forgeandfable.domain.model.MediaFormat
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class TorBoxAudioPart(
    val id: Int,
    val displayName: String,
    val path: String? = null,
    val size: Long = 0L,
    val format: MediaFormat = MediaFormat.UNKNOWN,
    val downloadUrl: String? = null,
    val localPath: String? = null,
)

object TorBoxAudioParts {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun encode(parts: List<TorBoxAudioPart>): String =
        json.encodeToString(parts.sortedWith(partComparator))

    fun decode(raw: String?): List<TorBoxAudioPart> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(TorBoxAudioPart.serializer()), raw)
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

    val partComparator: Comparator<TorBoxAudioPart> =
        compareBy<TorBoxAudioPart> { naturalSortKey(it.path ?: it.displayName) }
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
