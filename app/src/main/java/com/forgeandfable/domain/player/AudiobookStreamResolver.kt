package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity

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

/** Refresh data deliberately contains identities only; never credentials or expiring URLs. */
data class StreamRefreshDescriptor(
    val sourceType: SourceType,
    val itemId: String,
    val fileIds: List<String> = emptyList(),
) {
    enum class SourceType { DIRECT, TORBOX, REAL_DEBRID }
}
