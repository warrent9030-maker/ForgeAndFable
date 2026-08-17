package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.withSourceQuality
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.SourceQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceTrustMapperTest {
    @Test
    fun exactTitleAuthorKnownSizeRanksAboveWeakUnknownAuthor() {
        val target = item("The Hobbit", "J.R.R. Tolkien")
        val strong = item("The Hobbit", "J.R.R. Tolkien", size = 100)
        val weak = item("Hobbit Collection", "Unknown")

        assertTrue(SourceTrustMapper.score(target, strong) > SourceTrustMapper.score(target, weak))
    }

    @Test
    fun collapseDuplicatesKeepsDistinctFilesOnly() {
        val first = item("Book", "Author", sourceId = "same", size = 100)
        val duplicate = item("Book", "Author", sourceId = "same", size = 100)
        val distinct = item("Book", "Author", sourceId = "same", size = 200)

        assertEquals(2, SourceTrustMapper.collapseDuplicates(listOf(first, duplicate, distinct)).size)
    }

    @Test
    fun cachedSourceRanksAboveUncachedMatchWhenProviderEnabled() {
        val target = item("Project Hail Mary", "Andy Weir")
        val cached = item("Project Hail Mary", "Andy Weir", size = 100).copy(
            description = "Real-Debrid cached",
        )
        val uncached = item("Project Hail Mary", "Andy Weir", size = 100).copy(
            description = "Not cached",
        )

        assertTrue(
            SourceTrustMapper.score(target, cached, torBoxEnabled = false, realDebridEnabled = true) >
                SourceTrustMapper.score(target, uncached, torBoxEnabled = false, realDebridEnabled = true),
        )
    }

    @Test
    fun providerQualityBreaksATieBetweenEqualTitleMatches() {
        val target = item("Dune", "Frank Herbert")
        val high = item("Dune", "Frank Herbert", size = 100).withSourceQuality(
            SourceQuality.parse(scoreRaw = "96", tierRaw = "HQ"),
        )
        val low = item("Dune", "Frank Herbert", size = 100).withSourceQuality(
            SourceQuality.parse(scoreRaw = "20", tierRaw = "CAM"),
        )

        assertTrue(SourceTrustMapper.score(target, high) > SourceTrustMapper.score(target, low))
    }

    private fun item(
        title: String,
        author: String,
        sourceId: String = title,
        size: Long = 0L,
    ): LibraryItemEntity =
        LibraryItemEntity(
            title = title,
            author = author,
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.CUSTOM_SCRAPER,
            sourceId = sourceId,
            fileSize = size,
        )
}
