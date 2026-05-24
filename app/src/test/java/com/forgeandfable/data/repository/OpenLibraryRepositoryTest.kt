package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.model.OpenLibrarySearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenLibraryRepositoryTest {

    @Test
    fun broadHarryPotterQueryRanksSevenRowlingNovelsAboveFranchiseCompanionItems() {
        val novels = listOf(
            result("Harry Potter and the Philosopher's Stone", "J. K. Rowling", "Bloomsbury", "cover", 520, 60),
            result("Harry Potter and the Chamber of Secrets", "J. K. Rowling", "Bloomsbury", "cover", 470, 55),
            result("Harry Potter and the Prisoner of Azkaban", "J. K. Rowling", "Bloomsbury", "cover", 450, 52),
            result("Harry Potter and the Goblet of Fire", "J. K. Rowling", "Bloomsbury", "cover", 430, 50),
            result("Harry Potter and the Order of the Phoenix", "J. K. Rowling", "Bloomsbury", "cover", 410, 48),
            result("Harry Potter and the Half-Blood Prince", "J. K. Rowling", "Bloomsbury", "cover", 390, 46),
            result("Harry Potter and the Deathly Hallows", "J. K. Rowling", "Bloomsbury", "cover", 380, 44),
        )
        val companionItems = listOf(
            result("Harry Potter", "J. K. Rowling", "Scholastic", "cover", 600, 80),
            result("Harry Potter", "Kevin Wilson, Matthew Reinhart", "Insight Editions", "cover", 120, 15)
                .copy(description = "A Pop-Up Guide to Hogwarts"),
            result("Harry Potter: The Artifact Vault", "Jody Revenson", "Harper Design", "cover", 95, 12),
            result("Harry Potter: The Exhibition", "Betsy Holt", "Scholastic", "cover", 80, 10),
            result("Harry Potter Coloring Book", "Scholastic", "Scholastic", "cover", 150, 20),
            result("Harry Potter Complete Collection Boxed Set", "J. K. Rowling", "Scholastic", "cover", 700, 90),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "Harry potter",
            results = companionItems + novels,
        )

        val firstCompanionIndex = companionItems.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before companion results", ranked.indexOf(novel) < firstCompanionIndex)
        }
    }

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
