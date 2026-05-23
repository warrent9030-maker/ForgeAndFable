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
    fun shelvesForInfersHarryPotterOnlyWhenSeriesMetadataIsBlank() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(title = "Standalone", seriesName = ""),
                libraryItem(title = "Whitespace", seriesName = "   "),
                libraryItem(title = "Collected", seriesName = "Saga"),
                libraryItem(title = "Harry Potter and the Chamber of Secrets", seriesName = ""),
                libraryItem(title = "Harry Potter and the Philosopher's Stone", seriesName = "   "),
            ),
        )

        assertEquals(listOf("Harry Potter", "Saga"), shelves.map { it.name })
        assertEquals(
            listOf(
                "Harry Potter and the Philosopher's Stone",
                "Harry Potter and the Chamber of Secrets",
            ),
            shelves.first { it.name == "Harry Potter" }.items.map { it.item.title },
        )
        assertEquals(listOf("Collected"), shelves.first { it.name == "Saga" }.items.map { it.item.title })
    }

    @Test
    fun shelvesForKeepsExistingSeriesMetadataAuthoritative() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(
                    title = "Harry Potter and the Philosopher's Stone",
                    seriesName = "Wizarding World",
                ),
                libraryItem(
                    title = "Harry Potter and the Chamber of Secrets",
                    seriesName = "",
                ),
            ),
        )

        assertEquals(listOf("Harry Potter", "Wizarding World"), shelves.map { it.name })
        assertEquals(
            listOf("Harry Potter and the Chamber of Secrets"),
            shelves.first { it.name == "Harry Potter" }.items.map { it.item.title },
        )
        assertEquals(
            listOf("Harry Potter and the Philosopher's Stone"),
            shelves.first { it.name == "Wizarding World" }.items.map { it.item.title },
        )
    }

    @Test
    fun shelvesForKeepsExplicitSeriesNumberAuthoritativeOverInferredSorting() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(
                    title = "Harry Potter and the Chamber of Secrets",
                    seriesName = "",
                    seriesNumber = 0.5,
                ),
                libraryItem(
                    title = "Harry Potter and the Philosopher's Stone",
                    seriesName = "",
                    seriesNumber = null,
                ),
            ),
        )

        assertEquals(
            listOf(
                "Harry Potter and the Chamber of Secrets",
                "Harry Potter and the Philosopher's Stone",
            ),
            shelves.single().items.map { it.item.title },
        )
    }

    @Test
    fun shelvesForIgnoresNonCanonicalHarryPotterMentionsWithoutSeriesMetadata() {
        val shelves = LibrarySeriesMapper.shelvesFor(
            listOf(
                libraryItem(title = "A Cultural History of Harry Potter Fandom", seriesName = ""),
                libraryItem(title = "Standalone", seriesName = ""),
            ),
        )

        assertEquals(emptyList<LibrarySeriesShelf>(), shelves)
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
