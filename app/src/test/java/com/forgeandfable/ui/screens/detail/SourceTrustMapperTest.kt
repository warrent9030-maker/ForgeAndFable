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
    fun epubResultOutranksTheSameBookAsAzw3OrMobi() {
        val target = item("Dune", "Frank Herbert")
        val epub = item("Dune", "Frank Herbert", size = 100)
        val azw3 = epub.copy(format = MediaFormat.AZW3, sourceId = "azw3")
        val mobi = epub.copy(format = MediaFormat.MOBI, sourceId = "mobi")

        val ranked = SourceTrustMapper.rank(target, listOf(azw3, mobi, epub))

        assertEquals(listOf(MediaFormat.EPUB, MediaFormat.MOBI, MediaFormat.AZW3), ranked.map { it.format })
    }

    /** The preference is a nudge: a cached Kindle copy still beats an uncached EPUB. */
    @Test
    fun formatPreferenceDoesNotOverrideACachedSource() {
        val target = item("Dune", "Frank Herbert")
        val uncachedEpub = item("Dune", "Frank Herbert", size = 100).copy(description = "Not cached")
        val cachedAzw3 = item("Dune", "Frank Herbert", sourceId = "k", size = 100)
            .copy(format = MediaFormat.AZW3, description = "Real-Debrid cached")

        assertTrue(
            SourceTrustMapper.score(target, cachedAzw3, realDebridEnabled = true) >
                SourceTrustMapper.score(target, uncachedEpub, realDebridEnabled = true),
        )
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

    @Test
    fun rankPutsTheCachedCopyFirstWithinTheTopTier() {
        val target = item("Project Hail Mary", "Andy Weir")
        val uncached = item("Project Hail Mary", "Andy Weir", sourceId = "a", size = 100).copy(
            description = "Not cached",
        )
        val cached = item("Project Hail Mary", "Andy Weir", sourceId = "b", size = 100).copy(
            description = "TorBox cached",
        )
        val titleOnly = item("Project Hail Mary", "Someone Else", sourceId = "c", size = 100).copy(
            description = "TorBox cached",
        )

        val ranked = SourceTrustMapper.rank(
            target,
            listOf(titleOnly, uncached, cached),
            torBoxEnabled = true,
        )

        assertEquals(listOf(cached, uncached, titleOnly), ranked)
    }

    @Test
    fun rankKeepsEveryResultEvenWhenNothingMatches() {
        val target = item("Project Hail Mary", "Andy Weir")
        val items = listOf(
            item("Unrelated", "Nobody", sourceId = "x"),
            item("Also Unrelated", "Unknown", sourceId = "y"),
        )

        assertEquals(items.toSet(), SourceTrustMapper.rank(target, items).toSet())
        assertEquals(items.size, SourceTrustMapper.rank(target, items).size)
    }

    @Test
    fun rankUsesTrustScoreWhenTheBookHasNoAuthor() {
        val target = item("Dune", "")
        val plain = item("Dune", "Frank Herbert", sourceId = "a")
        val cached = item("Dune", "Frank Herbert", sourceId = "b").copy(description = "TorBox cached")

        assertEquals(listOf(cached, plain), SourceTrustMapper.rank(target, listOf(plain, cached), torBoxEnabled = true))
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
