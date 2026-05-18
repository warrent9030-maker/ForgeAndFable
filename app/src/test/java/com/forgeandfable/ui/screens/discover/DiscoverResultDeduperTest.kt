package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoverResultDeduperTest {

    @Test
    fun dedupeKeepsFirstItemForSameSourceAndSourceId() {
        val first = item(title = "The Book", sourceId = "abc")
        val duplicate = item(title = "The Book Deluxe", sourceId = "abc")

        val result = DiscoverResultDeduper.dedupe(listOf(first, duplicate))

        assertEquals(listOf(first), result)
    }

    @Test
    fun dedupeFallsBackToNormalizedTitleAndAuthorWhenSourceIdMissing() {
        val first = item(title = "The Obsidian Spire", author = "Elara Vance", sourceId = "")
        val duplicate = item(title = "the   obsidian-spire", author = "ELARA VANCE", sourceId = "")
        val other = item(title = "Atlas of the Void", author = "Elara Vance", sourceId = "")

        val result = DiscoverResultDeduper.dedupe(listOf(first, duplicate, other))

        assertEquals(listOf(first, other), result)
    }

    private fun item(
        title: String,
        author: String = "Author",
        source: ContentSource = ContentSource.AUDIBLE,
        sourceId: String,
    ) = LibraryItemEntity(
        title = title,
        author = author,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.MP3,
        source = source,
        sourceId = sourceId,
    )
}
