package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.withSourceQuality
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.SourceQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceResultDeduperTest {

    @Test
    fun collapsesCaseAndPunctuationVariantsOfSameTitle() {
        // Three results from upstream for "Brave New World" — different casing,
        // different source labels, same canonical book. Should collapse to one.
        val items = listOf(
            item(title = "Brave New World", sourceId = "solid-1", size = 504_000_000),
            item(title = "BRAVE NEW WORLD", sourceId = "torrentcsv-2", size = 504_000_000),
            item(title = "Brave new world", sourceId = "direct-3", size = 504_000_000),
        )

        val deduped = SourceResultDeduper.dedupe(items)

        assertEquals(1, deduped.size)
        assertEquals("Brave New World", deduped[0].title)
        // First-seen wins when all proxies tie (size + mediaType equal)
        assertEquals("solid-1", deduped[0].sourceId)
    }

    @Test
    fun keepsDistinctFormatsAsSeparateEntries() {
        // Same book, different formats (EPUB vs PDF) — these are legitimately
        // different downloads the user might want to choose between.
        val items = listOf(
            item(title = "Brave New World", format = MediaFormat.EPUB, sourceId = "epub-1"),
            item(title = "Brave New World", format = MediaFormat.PDF, sourceId = "pdf-1"),
        )

        val deduped = SourceResultDeduper.dedupe(items)

        assertEquals(2, deduped.size)
    }

    @Test
    fun keepsDistinctBooksSeparate() {
        val items = listOf(
            item(title = "Brave New World", sourceId = "1"),
            item(title = "1984", sourceId = "2"),
            item(title = "Fahrenheit 451", sourceId = "3"),
        )

        val deduped = SourceResultDeduper.dedupe(items)

        assertEquals(3, deduped.size)
    }

    @Test
    fun prefersLargerFileWhenQualityTies() {
        // Two results for the same book, same format. The bigger file has more
        // metadata (e.g. higher-quality scan) so should win.
        val items = listOf(
            item(title = "Project Hail Mary", sourceId = "small", size = 5_000_000),
            item(title = "Project Hail Mary", sourceId = "large", size = 500_000_000),
        )

        val deduped = SourceResultDeduper.dedupe(items)

        assertEquals(1, deduped.size)
        assertEquals("large", deduped[0].sourceId)
    }

    @Test
    fun prefersProviderQualityOverALargerFile() {
        val items = listOf(
            item(title = "Dune", sourceId = "large-low", size = 500_000_000).withSourceQuality(
                SourceQuality.parse(scoreRaw = "20", tierRaw = "CAM"),
            ),
            item(title = "Dune", sourceId = "small-hq", size = 5_000_000).withSourceQuality(
                SourceQuality.parse(scoreRaw = "96", tierRaw = "HQ"),
            ),
        )

        val deduped = SourceResultDeduper.dedupe(items)

        assertEquals(1, deduped.size)
        assertEquals("small-hq", deduped[0].sourceId)
    }

    @Test
    fun canonicalTitleCopyKeepsProviderQuality() {
        val items = listOf(
            item(title = "dune", sourceId = "a").withSourceQuality(
                SourceQuality.parse(scoreRaw = "84", tierRaw = "Standard"),
            ),
        )

        val deduped = SourceResultDeduper.dedupe(items)

        assertEquals("Dune", deduped.single().title)
        assertEquals("Standard · 84", deduped.single().sourceQuality?.displayLabel())
    }

    @Test
    fun preservesInputOrderOfSurvivors() {
        val items = listOf(
            item(title = "Alpha", sourceId = "a"),
            item(title = "Beta", sourceId = "b"),
            // Duplicate of Alpha, should be dropped, order preserved
            item(title = "ALPHA", sourceId = "a2"),
            item(title = "Gamma", sourceId = "c"),
        )

        val deduped = SourceResultDeduper.dedupe(items)

        assertEquals(listOf("a", "b", "c"), deduped.map { it.sourceId })
    }

    @Test
    fun canonicalTitleNormalizesCasing() {
        assertEquals("Brave New World", SourceResultDeduper.canonicalTitle("brave new world"))
        assertEquals("Brave New World", SourceResultDeduper.canonicalTitle("BRAVE NEW WORLD"))
        assertEquals("Brave New World", SourceResultDeduper.canonicalTitle("Brave New World"))
        // Hyphens and apostrophes preserved within tokens
        assertEquals("Anna's Brave New World", SourceResultDeduper.canonicalTitle("anna's brave new world"))
        assertEquals("Xyz-123", SourceResultDeduper.canonicalTitle("XYZ-123"))
        // Empty / whitespace-only passthrough
        assertEquals("", SourceResultDeduper.canonicalTitle(""))
        assertEquals("", SourceResultDeduper.canonicalTitle("   "))
        // Trims leading/trailing whitespace
        assertEquals("Brave New World", SourceResultDeduper.canonicalTitle("  Brave New World  "))
    }

    @Test
    fun emptyAndDistinctInputsBehaveAsExpected() {
        // Empty input → empty output, no NPE
        assertEquals(emptyList<LibraryItemEntity>(), SourceResultDeduper.dedupe(emptyList()))

        // Single input → returned (with canonical title)
        val single = listOf(item(title = "solo", sourceId = "s"))
        val dedupedSingle = SourceResultDeduper.dedupe(single)
        assertEquals(1, dedupedSingle.size)
        assertEquals("Solo", dedupedSingle[0].title)
        assertNotEquals("", dedupedSingle[0].title)
    }

    private fun item(
        title: String,
        author: String = "Unknown",
        format: MediaFormat = MediaFormat.EPUB,
        sourceId: String = title,
        size: Long = 0L,
    ): LibraryItemEntity =
        LibraryItemEntity(
            title = title,
            author = author,
            mediaType = MediaType.EBOOK,
            format = format,
            source = ContentSource.CUSTOM_SCRAPER,
            sourceId = sourceId,
            fileSize = size,
        )
}