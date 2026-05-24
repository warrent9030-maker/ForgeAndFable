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

    @Test
    fun dedupeMergesOpenLibraryAndGoogleBooksEbooksByTitleAndAuthor() {
        val openLibrary = item(
            title = "Harry Potter and the Sorcerer's Stone",
            author = "J. K. Rowling",
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "OL123W",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            coverUrl = null,
            description = "",
        )
        val googleBooks = item(
            title = "Harry Potter and the Sorcerer's Stone",
            author = "J. K. Rowling",
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = "google123",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            coverUrl = "https://books.google.com/cover.jpg",
            description = "A young wizard discovers his legacy.",
            pageCount = 320,
        )

        val result = DiscoverResultDeduper.dedupe(listOf(openLibrary, googleBooks))

        assertEquals(1, result.size)
        assertEquals(ContentSource.GOOGLE_BOOKS, result.single().source)
        assertEquals("https://books.google.com/cover.jpg", result.single().coverUrl)
        assertEquals("A young wizard discovers his legacy.", result.single().description)
        assertEquals(320, result.single().pageCount)
    }

    private fun item(
        title: String,
        author: String = "Author",
        source: ContentSource = ContentSource.AUDIBLE,
        sourceId: String,
        mediaType: MediaType = MediaType.AUDIOBOOK,
        format: MediaFormat = MediaFormat.MP3,
        coverUrl: String? = null,
        description: String = "",
        pageCount: Int = 0,
    ) = LibraryItemEntity(
        title = title,
        author = author,
        description = description,
        coverUrl = coverUrl,
        mediaType = mediaType,
        format = format,
        source = source,
        sourceId = sourceId,
        pageCount = pageCount,
    )
}
