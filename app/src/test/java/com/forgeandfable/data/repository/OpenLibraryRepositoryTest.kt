package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.model.OpenLibrarySearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenLibraryRepositoryTest {

    @Test
    fun harryPotterSorcererQueryRanksPhilosopherStoneRowlingWorkAboveSoundtrackAndKit() {
        val soundtrack = result(
            title = "Harry Potter and Sorcerer Stone Soundtrack",
            author = "Various Artists",
            publisher = "Music Publications",
            coverUrl = "https://example.com/soundtrack.jpg",
            editionCount = 2,
            ebookCount = 1,
        )
        val kit = result(
            title = "Harry Potter Sorcerer Stone Kit",
            author = "Delta Education",
            publisher = "Delta Education",
            coverUrl = "https://example.com/kit.jpg",
            editionCount = 4,
            ebookCount = 1,
        )
        val canonical = result(
            title = "Harry Potter and the Philosopher Stone",
            author = "J. K. Rowling",
            publisher = "Bloomsbury",
            coverUrl = "https://example.com/canonical.jpg",
            editionCount = 400,
            ebookCount = 40,
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "Harry potter sorcerer",
            results = listOf(soundtrack, kit, canonical),
        )

        assertEquals(canonical, ranked.first())
        assertTrue(ranked.indexOf(canonical) < ranked.indexOf(soundtrack))
        assertTrue(ranked.indexOf(canonical) < ranked.indexOf(kit))
    }

    private fun result(
        title: String,
        author: String,
        publisher: String,
        coverUrl: String?,
        editionCount: Int,
        ebookCount: Int,
    ) = OpenLibrarySearchResult(
        title = title,
        author = author,
        publisher = publisher,
        coverUrl = coverUrl,
        editionCount = editionCount,
        ebookCount = ebookCount,
    )
}
