package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverTasteProfileTest {

    @Test
    fun extractsTopGenresAuthorsAndSeriesFromLibraryAndRecentlyViewed() {
        val library = listOf(
            item(
                title = "Book A",
                author = "Brandon Sanderson",
                genres = "Fantasy, Epic",
                seriesName = "Stormlight Archive",
                seriesNumber = 1.0,
            ),
            item(
                title = "Book B",
                author = "Brandon Sanderson",
                genres = "Fantasy",
                seriesName = "Stormlight Archive",
                seriesNumber = 2.0,
            ),
            item(
                title = "Book C",
                author = "Andy Weir",
                genres = "Science Fiction",
            ),
        )
        val recent = listOf(
            item(
                title = "Recent Fantasy",
                author = "Patrick Rothfuss",
                genres = "Fantasy",
            ),
        )

        val profile = buildDiscoverTasteProfile(
            libraryItems = library,
            recentlyViewed = recent,
        )

        assertEquals(listOf("Fantasy", "Epic", "Science Fiction"), profile.topGenres)
        assertEquals(listOf("Brandon Sanderson", "Andy Weir", "Patrick Rothfuss"), profile.topAuthors)
        assertEquals("Stormlight Archive", profile.seriesInProgress.single().seriesName)
        assertEquals(2.0, profile.seriesInProgress.single().highestOwnedNumber!!, 0.0)
    }

    @Test
    fun emptyLibraryYieldsEmptyProfile() {
        val profile = buildDiscoverTasteProfile(emptyList(), emptyList())
        assertTrue(profile.topGenres.isEmpty())
        assertTrue(profile.topAuthors.isEmpty())
        assertTrue(profile.seriesInProgress.isEmpty())
        assertTrue(profile.isEmpty)
    }

    private fun item(
        title: String,
        author: String,
        genres: String = "",
        seriesName: String = "",
        seriesNumber: Double? = null,
    ) = LibraryItemEntity(
        title = title,
        author = author,
        genres = genres,
        seriesName = seriesName,
        seriesNumber = seriesNumber,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.AUDIBLE,
        sourceId = title,
    )
}
