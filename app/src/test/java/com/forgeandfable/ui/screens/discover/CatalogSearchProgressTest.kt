package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogSearchProgressTest {

    @Test
    fun statusLineListsOnlyProvidersStillLoading() {
        val started = CatalogSearchProgress.start(
            listOf(CatalogSearchProgress.GOOGLE_BOOKS, CatalogSearchProgress.OPEN_LIBRARY),
        )
        assertEquals(
            "Searching Google Books and Open Library…",
            CatalogSearchProgress.statusLine(started),
        )

        val googleDone = CatalogSearchProgress.succeed(
            current = started,
            name = CatalogSearchProgress.GOOGLE_BOOKS,
            items = listOf(ebook("Mistborn", ContentSource.GOOGLE_BOOKS, "gb")),
        )
        assertEquals(
            "Searching Open Library…",
            CatalogSearchProgress.statusLine(googleDone),
        )
        assertNull(
            CatalogSearchProgress.statusLine(
                CatalogSearchProgress.succeed(
                    current = googleDone,
                    name = CatalogSearchProgress.OPEN_LIBRARY,
                    items = emptyList(),
                ),
            ),
        )
    }

    @Test
    fun audiobookResultsStayEmptyUntilAudibleFinishes() {
        val started = CatalogSearchProgress.start(listOf(CatalogSearchProgress.AUDIBLE))
        assertTrue(
            CatalogSearchProgress.visibleResults(
                query = "Dune",
                filter = SearchMediaFilter.AUDIOBOOKS,
                providers = started,
            ).isEmpty(),
        )

        val done = CatalogSearchProgress.succeed(
            current = started,
            name = CatalogSearchProgress.AUDIBLE,
            items = listOf(audiobook("Dune", "audible-dune")),
        )
        assertEquals(
            listOf("Dune"),
            CatalogSearchProgress.visibleResults(
                query = "Dune",
                filter = SearchMediaFilter.AUDIOBOOKS,
                providers = done,
            ).map { it.title },
        )
    }

    @Test
    fun ebookResultsCanShowGoogleBooksBeforeOpenLibraryFinishes() {
        val started = CatalogSearchProgress.start(
            listOf(CatalogSearchProgress.GOOGLE_BOOKS, CatalogSearchProgress.OPEN_LIBRARY),
        )
        val googleDone = CatalogSearchProgress.succeed(
            current = started,
            name = CatalogSearchProgress.GOOGLE_BOOKS,
            items = listOf(ebook("Mistborn", ContentSource.GOOGLE_BOOKS, "gb")),
        )

        assertEquals(
            listOf("Mistborn"),
            CatalogSearchProgress.visibleResults(
                query = "Mistborn",
                filter = SearchMediaFilter.EBOOKS,
                providers = googleDone,
            ).map { it.title },
        )
    }

    @Test
    fun ebookResultsWaitForGoogleBooksSoOpenLibraryClutterDoesNotFlash() {
        val started = CatalogSearchProgress.start(
            listOf(CatalogSearchProgress.GOOGLE_BOOKS, CatalogSearchProgress.OPEN_LIBRARY),
        )
        val openLibraryFirst = CatalogSearchProgress.succeed(
            current = started,
            name = CatalogSearchProgress.OPEN_LIBRARY,
            items = listOf(
                ebook("Mistborn Saga 7 Book Series", ContentSource.OPEN_LIBRARY, "saga"),
            ),
        )

        assertTrue(
            CatalogSearchProgress.visibleResults(
                query = "Mistborn",
                filter = SearchMediaFilter.EBOOKS,
                providers = openLibraryFirst,
            ).isEmpty(),
        )
    }

    @Test
    fun finishedEbookSearchMergesOpenLibraryMatchesIntoGoogleBooks() {
        val started = CatalogSearchProgress.start(
            listOf(CatalogSearchProgress.GOOGLE_BOOKS, CatalogSearchProgress.OPEN_LIBRARY),
        )
        val googleDone = CatalogSearchProgress.succeed(
            current = started,
            name = CatalogSearchProgress.GOOGLE_BOOKS,
            items = listOf(ebook("Mistborn", ContentSource.GOOGLE_BOOKS, "gb")),
        )
        val bothDone = CatalogSearchProgress.succeed(
            current = googleDone,
            name = CatalogSearchProgress.OPEN_LIBRARY,
            items = listOf(
                ebook("Mistborn", ContentSource.OPEN_LIBRARY, "ol"),
                ebook("Mistborn Saga 7 Book Series", ContentSource.OPEN_LIBRARY, "saga"),
            ),
        )

        val visible = CatalogSearchProgress.visibleResults(
            query = "Mistborn",
            filter = SearchMediaFilter.EBOOKS,
            providers = bothDone,
        )
        assertEquals(listOf("gb"), visible.map { it.sourceId })
        assertTrue(visible.none { it.sourceId == "saga" })
    }

    @Test
    fun errorMessageWaitsUntilEveryProviderFinishes() {
        val started = CatalogSearchProgress.start(listOf(CatalogSearchProgress.AUDIBLE))
        assertNull(
            CatalogSearchProgress.errorMessage(
                filter = SearchMediaFilter.AUDIOBOOKS,
                providers = started,
            ),
        )

        val failed = CatalogSearchProgress.fail(
            current = started,
            name = CatalogSearchProgress.AUDIBLE,
            error = "timed out",
        )
        assertEquals(
            "Audible search failed: timed out",
            CatalogSearchProgress.errorMessage(
                filter = SearchMediaFilter.AUDIOBOOKS,
                providers = failed,
            ),
        )
    }

    @Test
    fun ebookErrorRequiresBothCataloguesToFail() {
        val started = CatalogSearchProgress.start(
            listOf(CatalogSearchProgress.GOOGLE_BOOKS, CatalogSearchProgress.OPEN_LIBRARY),
        )
        val googleFailed = CatalogSearchProgress.fail(
            current = started,
            name = CatalogSearchProgress.GOOGLE_BOOKS,
            error = "rate limited",
        )
        assertNull(
            CatalogSearchProgress.errorMessage(
                filter = SearchMediaFilter.EBOOKS,
                providers = googleFailed,
            ),
        )

        val bothFailed = CatalogSearchProgress.fail(
            current = googleFailed,
            name = CatalogSearchProgress.OPEN_LIBRARY,
            error = "offline",
        )
        assertEquals(
            "Ebook search failed.",
            CatalogSearchProgress.errorMessage(
                filter = SearchMediaFilter.EBOOKS,
                providers = bothFailed,
            ),
        )
    }

    @Test
    fun emptyFinishedSearchIsNoResultsFound() {
        val started = CatalogSearchProgress.start(listOf(CatalogSearchProgress.AUDIBLE))
        val empty = CatalogSearchProgress.succeed(
            current = started,
            name = CatalogSearchProgress.AUDIBLE,
            items = emptyList(),
        )
        assertEquals(
            "No results found.",
            CatalogSearchProgress.errorMessage(
                filter = SearchMediaFilter.AUDIOBOOKS,
                providers = empty,
            ),
        )
    }

    @Test
    fun `a search that reaches an offline catalogue recovers its feeds`() {
        assertEquals(
            SearchMediaFilter.EBOOKS,
            CatalogSearchProgress.feedsToRecover(
                filter = SearchMediaFilter.EBOOKS,
                audiobookCatalogueOffline = false,
                ebookCatalogueOffline = true,
            ),
        )
    }

    @Test
    fun `nothing to recover when that catalogue's feeds are live`() {
        assertEquals(
            null,
            CatalogSearchProgress.feedsToRecover(
                filter = SearchMediaFilter.AUDIOBOOKS,
                audiobookCatalogueOffline = false,
                ebookCatalogueOffline = true,
            ),
        )
    }

    private fun audiobook(title: String, sourceId: String) = LibraryItemEntity(
        title = title,
        author = "Frank Herbert",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.AUDIBLE,
        sourceId = sourceId,
    )

    private fun ebook(title: String, source: ContentSource, sourceId: String) = LibraryItemEntity(
        title = title,
        author = "Brandon Sanderson",
        mediaType = MediaType.EBOOK,
        format = MediaFormat.EPUB,
        source = source,
        sourceId = sourceId,
    )
}
