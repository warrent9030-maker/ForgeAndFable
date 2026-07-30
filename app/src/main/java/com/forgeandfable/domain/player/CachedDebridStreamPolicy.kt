package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity

/**
 * Decides whether a magnet/torrent scraper result should be prepared for stream via a
 * debrid provider that already has it cached.
 */
object CachedDebridStreamPolicy {
    fun resolveProvider(
        source: LibraryItemEntity,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
        torBoxLiveCached: Boolean? = null,
    ): DebridCacheProvider? {
        if (!isMagnetUrl(source.remoteUrl)) return null
        val hints = DebridCacheHints.fromDescription(source.description)
            .withLiveTorBoxCache(torBoxLiveCached)
        return hints.preferredProvider(torBoxEnabled, realDebridEnabled)
            ?: when {
                // Live TorBox hit even when scraper omitted/unknown cache metadata.
                torBoxEnabled && torBoxLiveCached == true -> DebridCacheProvider.TORBOX
                else -> null
            }
    }

    fun canAttemptCachedStream(
        source: LibraryItemEntity,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
        torBoxLiveCached: Boolean? = null,
    ): Boolean = resolveProvider(source, torBoxEnabled, realDebridEnabled, torBoxLiveCached) != null

    private fun isMagnetUrl(remoteUrl: String?): Boolean =
        remoteUrl?.trim()?.startsWith("magnet:", ignoreCase = true) == true
}

private fun DebridCacheHints.withLiveTorBoxCache(liveCached: Boolean?): DebridCacheHints =
    when (liveCached) {
        true -> copy(torBox = true)
        false -> copy(torBox = false)
        null -> this
    }
