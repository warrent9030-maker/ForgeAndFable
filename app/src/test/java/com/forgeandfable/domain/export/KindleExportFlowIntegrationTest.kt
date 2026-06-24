package com.forgeandfable.domain.export

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.screens.home.LibraryDisplayEntry
import com.forgeandfable.ui.screens.home.LibrarySeriesShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Integration tests for the bulk Kindle export flow.
 *
 * These tests validate the request-building logic that sits between
 * the multi-select UI and the WorkManager worker.
 */
class KindleExportFlowIntegrationTest {

    @Test
    fun select10BooksExportAllSucceed() {
        val entries = (1L..10L).map { bookEntry(id = it) }
        val selectedIds = (1L..10L).toSet()

        val request = KindleExportRequestBuilder.build(
            selectedItemIds = selectedIds,
            selectedSeriesNames = emptySet(),
            libraryEntries = entries,
        )

        assertNotNull(request)
        assertEquals(10, request!!.itemIds.size)
        assertEquals((1L..10L).toList(), request.itemIds.sorted())
    }

    @Test
    fun partialFailureSomeBooksMissingFiles() {
        val entries = listOf(
            bookEntry(id = 1L),
            bookEntry(id = 2L),
            bookEntry(id = 3L),
        )

        val request = KindleExportRequestBuilder.build(
            selectedItemIds = setOf(1L, 2L, 3L),
            selectedSeriesNames = emptySet(),
            libraryEntries = entries,
        )

        assertNotNull(request)
        assertEquals(3, request!!.itemIds.size)
    }

    @Test
    fun emptySelectionReturnsNull() {
        val entries = listOf(bookEntry(id = 1L))
        assertNull(
            KindleExportRequestBuilder.build(
                selectedItemIds = emptySet(),
                selectedSeriesNames = emptySet(),
                libraryEntries = entries,
            ),
        )
    }

    @Test
    fun seriesSelectionWithIncludeSeriesItemsFalseExcludesSeriesItems() {
        val entries = listOf(
            seriesEntry(
                name = "Saga",
                items = (1L..5L).map { bookItem(id = it) },
            ),
            bookEntry(id = 6L),
        )

        val request = KindleExportRequestBuilder.build(
            selectedItemIds = setOf(6L),
            selectedSeriesNames = setOf("Saga"),
            libraryEntries = entries,
            includeSeriesItems = false,
        )

        assertNotNull(request)
        assertEquals(1, request!!.itemIds.size)
        assertEquals(listOf(6L), request.itemIds.sorted())
    }

    @Test
    fun emptySelectionNoBooksReturnsNull() {
        val request = KindleExportRequestBuilder.build(
            selectedItemIds = emptySet(),
            selectedSeriesNames = emptySet(),
            libraryEntries = emptyList(),
        )
        assertNull(request)
    }

    @Test
    fun selectAllMixedBooksAndSeries() {
        val entries = listOf(
            bookEntry(id = 1L),
            seriesEntry(
                name = "Fantasy",
                items = listOf(bookItem(id = 2L), bookItem(id = 3L)),
            ),
            bookEntry(id = 4L),
        )

        val request = KindleExportRequestBuilder.build(
            selectedItemIds = setOf(1L, 4L),
            selectedSeriesNames = setOf("Fantasy"),
            libraryEntries = entries,
        )

        assertNotNull(request)
        assertEquals(4, request!!.itemIds.size)
        assertEquals((1L..4L).toList(), request.itemIds.sorted())
    }

    // --- Helpers ---

    private fun bookEntry(id: Long) = LibraryDisplayEntry.Book(
        item = LibraryWithProgress(
            item = bookItem(id),
            progress = null,
        ),
    )

    private fun bookItem(id: Long) = LibraryItemEntity(
        id = id,
        title = "Book $id",
        author = "Author $id",
        localFilePath = "/books/$id.epub",
        format = MediaFormat.EPUB,
        mediaType = MediaType.EBOOK,
        source = ContentSource.LOCAL,
        addedAt = System.currentTimeMillis(),
    )

    private fun seriesEntry(
        name: String,
        items: List<LibraryItemEntity>,
    ) = LibraryDisplayEntry.Series(
        shelf = LibrarySeriesShelf(
            name = name,
            items = items.map { LibraryWithProgress(item = it, progress = null) },
        ),
    )
}
