package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceSearchProgressTest {

    @Test
    fun placeholdersMarkEveryNamedScraperAsLoading() {
        val placeholders = SourceSearchProgress.placeholders(listOf("Best Search", "Open Library"))

        assertEquals(listOf("Best Search", "Open Library"), placeholders.map { it.scraperName })
        assertTrue(placeholders.all { it.isLoading })
        assertTrue(placeholders.all { it.items.isEmpty() })
        assertTrue(placeholders.all { it.error == null })
        assertTrue(SourceSearchProgress.isSearching(placeholders))
    }

    @Test
    fun completeReplacesOnlyTheMatchingScraper() {
        val started = SourceSearchProgress.placeholders(listOf("Best Search", "Open Library"))
        val completed = SourceSearchProgress.complete(
            current = started,
            completed = SourceResult(
                scraperName = "Best Search",
                items = listOf(item("Dune")),
            ),
        )

        val bestSearch = completed.single { it.scraperName == "Best Search" }
        val openLibrary = completed.single { it.scraperName == "Open Library" }

        assertFalse(bestSearch.isLoading)
        assertEquals(listOf("Dune"), bestSearch.items.map { it.title })
        assertTrue(openLibrary.isLoading)
        assertTrue(SourceSearchProgress.isSearching(completed))
    }

    @Test
    fun completeKeepsProviderOrderSoCardsDoNotJump() {
        val started = SourceSearchProgress.placeholders(listOf("Slow", "Fast"))
        val completed = SourceSearchProgress.complete(
            current = started,
            completed = SourceResult(scraperName = "Fast", items = listOf(item("Dune"))),
        )

        assertEquals(listOf("Slow", "Fast"), completed.map { it.scraperName })
    }

    @Test
    fun completeRecordsAProviderErrorWithoutDroppingTheRow() {
        val started = SourceSearchProgress.placeholders(listOf("Best Search"))
        val completed = SourceSearchProgress.complete(
            current = started,
            completed = SourceResult(
                scraperName = "Best Search",
                items = emptyList(),
                error = "Search timed out. Try again later.",
            ),
        )

        assertFalse(completed.single().isLoading)
        assertEquals("Search timed out. Try again later.", completed.single().error)
        assertFalse(SourceSearchProgress.isSearching(completed))
    }

    @Test
    fun completeIgnoresAnUnknownProviderName() {
        val started = SourceSearchProgress.placeholders(listOf("Best Search"))
        val completed = SourceSearchProgress.complete(
            current = started,
            completed = SourceResult(scraperName = "Stale retry", items = listOf(item("Dune"))),
        )

        assertEquals(started, completed)
    }

    @Test
    fun statusLineNamesTheWholeSearchThenTheRemainder() {
        val started = SourceSearchProgress.placeholders(listOf("Best Search", "Open Library"))
        assertEquals("Searching 2 sources…", SourceSearchProgress.statusLine(started))

        val oneDone = SourceSearchProgress.complete(
            current = started,
            completed = SourceResult(scraperName = "Best Search", items = listOf(item("Dune"))),
        )
        assertEquals("Searching 1 more source…", SourceSearchProgress.statusLine(oneDone))

        val finished = SourceSearchProgress.complete(
            current = oneDone,
            completed = SourceResult(scraperName = "Open Library", items = emptyList()),
        )
        assertNull(SourceSearchProgress.statusLine(finished))
    }

    @Test
    fun emptyPlaceholderListIsNotASearchInProgress() {
        assertFalse(SourceSearchProgress.isSearching(emptyList()))
        assertNull(SourceSearchProgress.statusLine(emptyList()))
    }

    @Test
    fun finishedEmptyProviderStillShowsACard() {
        val result = SourceResult("Best Search", items = emptyList(), isLoading = false)
        assertTrue(SourceSearchProgress.shouldShowCard(result, visibleItemCount = 0))
    }

    @Test
    fun providerWhoseOnlyHitIsTheRecommendationDoesNotShowAnEmptyCard() {
        val result = SourceResult("Best Search", items = listOf(item("Dune")), isLoading = false)
        assertFalse(SourceSearchProgress.shouldShowCard(result, visibleItemCount = 0))
    }

    @Test
    fun loadingProviderShowsACardEvenWithNoItemsYet() {
        val result = SourceResult("Best Search", items = emptyList(), isLoading = true)
        assertTrue(SourceSearchProgress.shouldShowCard(result, visibleItemCount = 0))
    }

    private fun item(title: String) = LibraryItemEntity(
        title = title,
        author = "Frank Herbert",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = title.lowercase(),
    )
}
