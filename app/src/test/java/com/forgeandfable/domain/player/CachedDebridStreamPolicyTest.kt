package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CachedDebridStreamPolicyTest {
    @Test
    fun prefersRealDebridWhenHintSaysCachedAndEnabled() {
        val source = magnet("Real-Debrid cached • M4B")
        assertEquals(
            DebridCacheProvider.REAL_DEBRID,
            CachedDebridStreamPolicy.resolveProvider(
                source = source,
                torBoxEnabled = true,
                realDebridEnabled = true,
            ),
        )
    }

    @Test
    fun usesLiveTorBoxCacheWhenScraperHintMissing() {
        val source = magnet("M4B")
        assertEquals(
            DebridCacheProvider.TORBOX,
            CachedDebridStreamPolicy.resolveProvider(
                source = source,
                torBoxEnabled = true,
                realDebridEnabled = false,
                torBoxLiveCached = true,
            ),
        )
    }

    @Test
    fun fallsBackToEnabledProviderForUncachedMagnet() {
        assertEquals(
            DebridCacheProvider.REAL_DEBRID,
            CachedDebridStreamPolicy.resolveProvider(
                source = magnet("Not cached"),
                torBoxEnabled = true,
                realDebridEnabled = true,
                torBoxLiveCached = false,
            ),
        )
        assertEquals(
            DebridCacheProvider.TORBOX,
            CachedDebridStreamPolicy.resolveProvider(
                source = magnet("Not cached"),
                torBoxEnabled = true,
                realDebridEnabled = false,
                torBoxLiveCached = false,
            ),
        )
    }

    @Test
    fun returnsNullWhenNoDebridProviderEnabled() {
        assertNull(
            CachedDebridStreamPolicy.resolveProvider(
                source = magnet("Not cached"),
                torBoxEnabled = false,
                realDebridEnabled = false,
            ),
        )
        assertFalse(
            CachedDebridStreamPolicy.canAttemptDebridStream(
                source = magnet("Not cached"),
                torBoxEnabled = false,
                realDebridEnabled = false,
            ),
        )
    }

    @Test
    fun ignoresNonMagnetSources() {
        val source = magnet("TorBox cached").copy(remoteUrl = "https://cdn.example/book.m4b")
        assertNull(
            CachedDebridStreamPolicy.resolveProvider(
                source = source,
                torBoxEnabled = true,
                realDebridEnabled = false,
            ),
        )
        assertTrue(!CachedDebridStreamPolicy.canAttemptDebridStream(source, true, false))
    }

    private fun magnet(description: String) = LibraryItemEntity(
        title = "Book",
        author = "Author",
        description = description,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "hash",
        remoteUrl = "magnet:?xt=urn:btih:abcdef0123456789abcdef0123456789abcdef01",
    )
}
