package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySeriesMapperTest {

    @Test
    fun shelvesForIgnoresItemsWithoutSeriesMetadata() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(title = "Standalone", seriesName = ""),
                libraryItem(title = "Whitespace", seriesName = "   "),
                libraryItem(title = "Collected", seriesName = "Saga"),
            ),
        )

        assertEquals(1, shelves.size)
        assertEquals("Saga", shelves.single().name)
        assertEquals(listOf("Collected"), shelves.single().items.map { it.item.title })
    }

    @Test
    fun shelvesForSortsShelvesBySeriesNameIgnoringCase() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(title = "Book C", seriesName = "Zephyr"),
                libraryItem(title = "Book A", seriesName = "atlas"),
                libraryItem(title = "Book B", seriesName = "Beacon"),
            ),
        )

        assertEquals(listOf("atlas", "Beacon", "Zephyr"), shelves.map { it.name })
    }

    @Test
    fun shelvesForSortsSeriesItemsByNumberThenTitle() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(title = "Third", seriesName = "Saga", seriesNumber = 3.0),
                libraryItem(title = "First", seriesName = "Saga", seriesNumber = 1.0),
                libraryItem(title = "Second", seriesName = "Saga", seriesNumber = 2.0),
                libraryItem(title = "Appendix", seriesName = "Saga", seriesNumber = null),
            ),
        )

        assertEquals(
            listOf("First", "Second", "Third", "Appendix"),
            shelves.single().items.map { it.item.title },
        )
    }

    @Test
    fun shelvesForSortsUnnumberedItemsByTitleAfterNumberedItems() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(title = "Zenith", seriesName = "Saga", seriesNumber = null),
                libraryItem(title = "Alpha", seriesName = "Saga", seriesNumber = null),
                libraryItem(title = "Volume One", seriesName = "Saga", seriesNumber = 1.0),
            ),
        )

        assertEquals(
            listOf("Volume One", "Alpha", "Zenith"),
            shelves.single().items.map { it.item.title },
        )
    }

    private fun libraryItem(
        title: String,
        seriesName: String,
        seriesNumber: Double? = null,
    ) = LibraryWithProgress(
        item = LibraryItemEntity(
            title = title,
            author = "Author",
            seriesName = seriesName,
            seriesNumber = seriesNumber,
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.OPEN_LIBRARY,
        ),
        progress = null,
    )
}
