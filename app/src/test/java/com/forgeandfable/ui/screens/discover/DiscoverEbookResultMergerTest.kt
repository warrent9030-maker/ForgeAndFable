package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverEbookResultMergerTest {

    @Test
    fun googleBooksResultsSuppressUniqueOpenLibraryClutter() {
        val finalEmpire = item(
            title = "Mistborn: The Final Empire",
            author = "Brandon Sanderson",
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = "gb-final-empire",
            coverUrl = "https://books.google.com/final.jpg",
        )
        val wellOfAscension = item(
            title = "Mistborn: The Well of Ascension",
            author = "Brandon Sanderson",
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = "gb-well",
            coverUrl = "https://books.google.com/well.jpg",
        )
        val matchingOpenLibrary = item(
            title = "mistborn the final empire",
            author = "BRANDON SANDERSON",
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "OL-final-empire",
        )
        val openLibraryClutter = listOf(
            item("Mistborn Segunda Era Collection", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "segunda"),
            item("Mistborn Saga 7 Book Series", "Collection Press", ContentSource.OPEN_LIBRARY, "saga"),
            item("Mistborn: A BookCaps Study Guide", "BookCaps", ContentSource.OPEN_LIBRARY, "bookcaps"),
            item("Mistborn", "Unknown Author", ContentSource.OPEN_LIBRARY, "placeholder"),
        )

        val result = DiscoverEbookResultMerger.merge(
            googleBooks = listOf(finalEmpire, wellOfAscension),
            openLibrary = listOf(matchingOpenLibrary) + openLibraryClutter,
        )

        assertEquals(listOf(finalEmpire, wellOfAscension, matchingOpenLibrary), result)
        openLibraryClutter.forEach { clutter ->
            assertFalse("${clutter.title} should not be visible", result.contains(clutter))
        }
    }

    @Test
    fun openLibraryIsFullFallbackWhenGoogleBooksReturnsNothing() {
        val openLibraryResults = listOf(
            item("Mistborn", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "mistborn"),
            item("Mistborn: The Final Empire", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "final"),
        )

        val result = DiscoverEbookResultMerger.merge(
            googleBooks = emptyList(),
            openLibrary = openLibraryResults,
        )

        assertEquals(openLibraryResults, result)
    }

    @Test
    fun matchedOpenLibraryCanEnrichGoogleBooksWhileDisplayedSourceStaysGoogleBooks() {
        val googleBooks = item(
            title = "Mistborn: The Final Empire",
            author = "Brandon Sanderson",
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = "gb-final-empire",
            description = "",
            pageCount = 0,
        )
        val openLibrary = item(
            title = "Mistborn: The Final Empire",
            author = "Brandon Sanderson",
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "OL-final-empire",
            coverUrl = "https://covers.openlibrary.org/final.jpg",
            description = "Open Library description",
            pageCount = 541,
        )

        val merged = DiscoverResultDeduper.dedupe(
            DiscoverEbookResultMerger.merge(
                googleBooks = listOf(googleBooks),
                openLibrary = listOf(openLibrary),
            ),
        ).single()

        assertEquals(ContentSource.GOOGLE_BOOKS, merged.source)
        assertEquals("gb-final-empire", merged.sourceId)
        assertEquals("https://covers.openlibrary.org/final.jpg", merged.coverUrl)
        assertEquals("Open Library description", merged.description)
        assertEquals(541, merged.pageCount)
    }

    @Test
    fun authorSuffixesDoNotPreventFallbackEnrichment() {
        val googleBooks = item(
            title = "Mistborn: The Final Empire",
            author = "Brandon Sanderson",
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = "gb-final-empire",
            description = "",
        )
        val openLibrary = item(
            title = "Mistborn: The Final Empire",
            author = "Brandon Sanderson Jr.",
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "OL-final-empire",
            description = "Open Library description",
        )

        val merged = DiscoverResultDeduper.dedupe(
            DiscoverEbookResultMerger.merge(
                googleBooks = listOf(googleBooks),
                openLibrary = listOf(openLibrary),
            ),
        ).single()

        assertEquals(ContentSource.GOOGLE_BOOKS, merged.source)
        assertEquals("Open Library description", merged.description)
    }

    @Test
    fun finalEbookResultListUsesOpenLibraryFallbackWhenGoogleBooksFailsOrIsEmpty() {
        val openLibraryResults = listOf(
            item(
                "Mistborn",
                "Brandon Sanderson",
                ContentSource.OPEN_LIBRARY,
                "mistborn-collection",
                coverUrl = "cover",
                description = "The Mistborn Trilogy boxed collection",
            ),
            item("Mistborn", "Unknown Author", ContentSource.OPEN_LIBRARY, "placeholder"),
            item("Mistborn Segunda Era Collection", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "segunda", coverUrl = "cover"),
            item("Mistborn Trilogy Boxed Set", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "boxed", coverUrl = "cover"),
            item("The Final Empire", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "final", coverUrl = "cover"),
            item("The Well of Ascension", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "well", coverUrl = "cover"),
            item("The Hero of Ages: Book Three of Mistborn", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "hero", coverUrl = "cover"),
            item("The Alloy of Law: A Mistborn Novel", "Brandon Sanderson", ContentSource.OPEN_LIBRARY, "alloy", coverUrl = "cover"),
        )

        // Google Books public volumes can rate-limit as an empty result path; fallback quality
        // still depends on Open Library ranking before these rows are shown in Discover.
        val visibleResults = DiscoverSearchRanker.rank(
            query = "mistborn",
            items = DiscoverResultDeduper.dedupe(
                DiscoverEbookResultMerger.merge(
                    googleBooks = emptyList(),
                    openLibrary = openLibraryResults,
                ),
            ),
        )

        assertTrue(visibleResults.isNotEmpty())
        assertEquals(ContentSource.OPEN_LIBRARY, visibleResults.first().source)
        assertEquals("The Final Empire", visibleResults.first().title)
        assertTrue(
            visibleResults.indexOfFirst { it.sourceId == "boxed" } >
                visibleResults.indexOfFirst { it.sourceId == "alloy" },
        )
        assertTrue(
            visibleResults.indexOfFirst { it.sourceId == "placeholder" } >
                visibleResults.indexOfFirst { it.sourceId == "hero" },
        )
    }

    private fun item(
        title: String,
        author: String,
        source: ContentSource,
        sourceId: String,
        coverUrl: String? = null,
        description: String = "",
        pageCount: Int = 0,
    ) = LibraryItemEntity(
        title = title,
        author = author,
        description = description,
        coverUrl = coverUrl,
        mediaType = MediaType.EBOOK,
        format = MediaFormat.EPUB,
        source = source,
        sourceId = sourceId,
        pageCount = pageCount,
    )
}
