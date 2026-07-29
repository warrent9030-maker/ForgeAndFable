package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.TorBoxSourceType

interface AudiobookStreamResolver {
    suspend fun resolve(source: LibraryItemEntity): AudiobookStreamResult
    suspend fun refresh(descriptor: StreamRefreshDescriptor): AudiobookStreamResult
}

sealed interface AudiobookStreamResult {
    data class Playable(
        val urls: List<String>,
        val stablePartIds: List<String>,
        val partDurationsMs: List<Long>,
        val refreshDescriptor: StreamRefreshDescriptor?,
    ) : AudiobookStreamResult
    data class ProviderUnavailable(val provider: String) : AudiobookStreamResult
    data object UnsupportedSource : AudiobookStreamResult
    data object NoPlayableAudio : AudiobookStreamResult
    data class ResolutionFailed(val userMessage: String) : AudiobookStreamResult
}

/** Refresh data is deliberately secret-free: durable identities plus non-sensitive timing metadata. */
data class StreamRefreshDescriptor(
    val sourceType: SourceType,
    val itemId: String,
    val fileIds: List<String> = emptyList(),
    val torBoxSourceType: TorBoxSourceType? = null,
    val partDurationsMs: List<Long> = emptyList(),
) {
    enum class SourceType { TORBOX, REAL_DEBRID }
}
