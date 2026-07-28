package com.forgeandfable.domain.player

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class PlaybackDescriptor(
    val libraryItemId: Long,
    val urls: List<String>,
    val partDurationsMs: List<Long>,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val positionMs: Long,
    val updatedAt: Long,
)

@Singleton
class PlaybackDescriptorStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences = context.getSharedPreferences("playback_descriptor", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun read(): PlaybackDescriptor? = preferences.getString(KEY, null)?.let { encoded ->
        runCatching { json.decodeFromString<PlaybackDescriptor>(encoded) }.getOrNull()
    }

    fun write(descriptor: PlaybackDescriptor) {
        preferences.edit(commit = true) { putString(KEY, json.encodeToString(descriptor)) }
    }

    fun updatePosition(itemId: Long, positionMs: Long, updatedAt: Long) {
        val current = read()?.takeIf { it.libraryItemId == itemId } ?: return
        write(current.copy(positionMs = positionMs, updatedAt = updatedAt))
    }

    fun clear() {
        preferences.edit(commit = true) { remove(KEY) }
    }

    companion object {
        private const val KEY = "current"
    }
}

object PlaybackDescriptorRestorePolicy {
    fun playableUrls(urls: List<String>): List<String>? {
        val cleaned = urls.filter { it.isNotBlank() }
        if (cleaned.isEmpty()) return null
        if (cleaned.any { url ->
                url.startsWith("/") && (!File(url).isFile || !File(url).canRead())
            }
        ) return null
        if (cleaned.any { url ->
                !url.startsWith("/") &&
                    !url.startsWith("https://") &&
                    !url.startsWith("http://") &&
                    !url.startsWith("content://") &&
                    !url.startsWith("file://")
            }
        ) return null
        return cleaned
    }
}
