package com.forgeandfable.domain.player

import android.content.Context
import androidx.core.content.edit
import com.forgeandfable.data.repository.TorBoxSourceType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class PlaybackRefreshIdentity(
    val sourceType: String,
    val itemId: String,
    val fileIds: List<String> = emptyList(),
    val torBoxSourceType: String? = null,
    val partDurationsMs: List<Long> = emptyList(),
) {
    fun toDescriptor(): StreamRefreshDescriptor? = runCatching {
        StreamRefreshDescriptor(
            sourceType = StreamRefreshDescriptor.SourceType.valueOf(sourceType),
            itemId = itemId,
            fileIds = fileIds,
            torBoxSourceType = torBoxSourceType?.let(TorBoxSourceType::valueOf),
            partDurationsMs = partDurationsMs,
        )
    }.getOrNull()

    companion object {
        fun from(descriptor: StreamRefreshDescriptor) = PlaybackRefreshIdentity(
            sourceType = descriptor.sourceType.name,
            itemId = descriptor.itemId,
            fileIds = descriptor.fileIds,
            torBoxSourceType = descriptor.torBoxSourceType?.name,
            partDurationsMs = descriptor.partDurationsMs,
        )
    }
}

@Serializable
data class PlaybackDescriptor(
    val libraryItemId: Long,
    val urls: List<String> = emptyList(),
    val partDurationsMs: List<Long> = emptyList(),
    val title: String = "",
    val author: String = "",
    val coverUrl: String? = null,
    val positionMs: Long = 0L,
    val updatedAt: Long = 0L,
    val refreshIdentity: PlaybackRefreshIdentity? = null,
)

object PlaybackDescriptorCodec {
    private val json = Json { ignoreUnknownKeys = true }
    fun encode(descriptor: PlaybackDescriptor): String = json.encodeToString(
        descriptor.copy(
            urls = descriptor.urls.filterNot { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) },
            coverUrl = descriptor.coverUrl?.takeUnless { '?' in it || '#' in it },
        ),
    )
    fun decode(encoded: String): PlaybackDescriptor? = runCatching {
        json.decodeFromString<PlaybackDescriptor>(encoded)
    }.getOrNull()
}

@Singleton
class PlaybackDescriptorStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences = context.getSharedPreferences("playback_descriptor", Context.MODE_PRIVATE)
    fun read(): PlaybackDescriptor? = preferences.getString(KEY, null)?.let(PlaybackDescriptorCodec::decode)
    fun write(descriptor: PlaybackDescriptor) { preferences.edit(commit = true) { putString(KEY, PlaybackDescriptorCodec.encode(descriptor)) } }
    fun updatePosition(itemId: Long, positionMs: Long, updatedAt: Long) {
        read()?.takeIf { it.libraryItemId == itemId }?.let { write(it.copy(positionMs = positionMs, updatedAt = updatedAt)) }
    }
    fun clear() { preferences.edit(commit = true) { remove(KEY) } }
    companion object { private const val KEY = "current" }
}

object PlaybackDescriptorRestorePolicy {
    fun durableLocalUrls(urls: List<String>): List<String>? =
        urls.takeIf { candidates -> candidates.none { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) } }
            ?.let(::playableUrls)

    fun playableUrls(urls: List<String>): List<String>? {
        val cleaned = urls.filter { it.isNotBlank() }
        if (cleaned.isEmpty()) return null
        if (cleaned.any { it.startsWith("/") && (!File(it).isFile || !File(it).canRead()) }) return null
        if (cleaned.any { !it.startsWith("/") && !it.startsWith("https://") && !it.startsWith("http://") && !it.startsWith("content://") && !it.startsWith("file://") }) return null
        return cleaned
    }
}
