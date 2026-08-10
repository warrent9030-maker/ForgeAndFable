package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity

/**
 * Chooses a debrid provider for magnet/torrent stream preparation.
 *
 * Cached providers are preferred when known. Otherwise any enabled debrid
 * provider can still add the magnet and stream once files are ready — without
 * downloading the audiobook to device storage first.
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
        hints.preferredProvider(torBoxEnabled, realDebridEnabled)?.let { return it }
        if (torBoxEnabled && torBoxLiveCached == true) return DebridCacheProvider.TORBOX
        // Uncached / unknown: still stream via an enabled provider (RD first, matching downloads).
        return when {
            realDebridEnabled -> DebridCacheProvider.REAL_DEBRID
            torBoxEnabled -> DebridCacheProvider.TORBOX
            else -> null
        }
    }

    fun canAttemptDebridStream(
        source: LibraryItemEntity,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
        torBoxLiveCached: Boolean? = null,
    ): Boolean = resolveProvider(source, torBoxEnabled, realDebridEnabled, torBoxLiveCached) != null

    @Deprecated(
        message = "Use canAttemptDebridStream",
        replaceWith = ReplaceWith("canAttemptDebridStream(source, torBoxEnabled, realDebridEnabled, torBoxLiveCached)"),
    )
    fun canAttemptCachedStream(
        source: LibraryItemEntity,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
        torBoxLiveCached: Boolean? = null,
    ): Boolean = canAttemptDebridStream(source, torBoxEnabled, realDebridEnabled, torBoxLiveCached)

    private fun isMagnetUrl(remoteUrl: String?): Boolean =
        remoteUrl?.trim()?.startsWith("magnet:", ignoreCase = true) == true
}

private fun DebridCacheHints.withLiveTorBoxCache(liveCached: Boolean?): DebridCacheHints =
    when (liveCached) {
        true -> copy(torBox = true)
        false -> copy(torBox = false)
        null -> this
    }
