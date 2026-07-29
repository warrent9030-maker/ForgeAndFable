package com.forgeandfable.domain.player

import android.content.Context
import android.content.SharedPreferences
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
        val resolvedSourceType = StreamRefreshDescriptor.SourceType.valueOf(sourceType)
        val resolvedItemId = itemId.trim().takeIf(String::isNotEmpty) ?: return null
        StreamRefreshDescriptor(
            sourceType = resolvedSourceType,
            itemId = resolvedItemId,
            fileIds = fileIds.filter(String::isNotBlank),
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
            urls = descriptor.urls.filterNot(::isRemoteHttpUrl),
            coverUrl = descriptor.coverUrl?.takeUnless(::isRemoteHttpUrl),
        ),
    )
    fun decode(encoded: String): PlaybackDescriptor? = runCatching {
        json.decodeFromString<PlaybackDescriptor>(encoded)
    }.getOrNull()

    private fun isRemoteHttpUrl(value: String): Boolean =
        value.startsWith("http://", ignoreCase = true) || value.startsWith("https://", ignoreCase = true)
}

@Singleton
class PlaybackDescriptorStore internal constructor(
    private val preferences: SharedPreferences,
) {
    @Inject constructor(@ApplicationContext context: Context) : this(
        context.getSharedPreferences("playback_descriptor", Context.MODE_PRIVATE),
    )
    fun read(): PlaybackDescriptor? = preferences.getString(KEY, null)?.let(PlaybackDescriptorCodec::decode)
    fun write(descriptor: PlaybackDescriptor) { preferences.edit(commit = true) { putString(KEY, PlaybackDescriptorCodec.encode(descriptor)) } }
    fun updatePosition(itemId: Long, positionMs: Long, updatedAt: Long) {
        read()?.takeIf { it.libraryItemId == itemId }?.let { write(it.copy(positionMs = positionMs, updatedAt = updatedAt)) }
    }
    fun clear() { preferences.edit(commit = true) { remove(KEY) } }
    companion object { private const val KEY = "current" }
}

object PlaybackDescriptorRestorationPlan {
    sealed interface Decision {
        data class RestoreLocal(val urls: List<String>) : Decision
        data class RefreshRemote(val descriptor: StreamRefreshDescriptor) : Decision
        data object Clear : Decision
    }

    fun decide(descriptor: PlaybackDescriptor): Decision {
        descriptor.refreshIdentity?.let { identity ->
            return identity.toDescriptor()?.let(Decision::RefreshRemote) ?: Decision.Clear
        }
        return PlaybackDescriptorRestorePolicy.durableLocalUrls(descriptor.urls)
            ?.let(Decision::RestoreLocal)
            ?: Decision.Clear
    }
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
