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

class MetadataEditMapperTest {

    @Test
    fun fromItemMapsEditableFields() {
        val form = MetadataEditMapper.fromItem(
            LibraryItemEntity(
                title = "Title",
                author = "Author",
                description = "Description",
                seriesName = "Series",
                seriesNumber = 2.0,
                mediaType = MediaType.EBOOK,
                format = MediaFormat.EPUB,
                source = ContentSource.OPEN_LIBRARY,
            ),
        )

        assertEquals("Title", form.title)
        assertEquals("Author", form.author)
        assertEquals("Description", form.description)
        assertEquals("Series", form.seriesName)
        assertEquals("2", form.seriesNumber)
    }

    @Test
    fun validateTrimsMetadataAndParsesSeriesNumber() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(
                title = "  The Book  ",
                author = "  The Author  ",
                description = "  Text  ",
                seriesName = "  Saga  ",
                seriesNumber = " 1.5 ",
            ),
        )

        assertTrue(result.isValid)
        assertEquals("The Book", result.metadata?.title)
        assertEquals("The Author", result.metadata?.author)
        assertEquals("Text", result.metadata?.description)
        assertEquals("Saga", result.metadata?.seriesName)
        assertEquals(1.5, result.metadata?.seriesNumber ?: 0.0, 0.0)
    }

    @Test
    fun validateAllowsBlankSeries() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(
                title = "Book",
                author = "Author",
                seriesName = "",
                seriesNumber = "",
            ),
        )

        assertTrue(result.isValid)
        assertEquals("", result.metadata?.seriesName)
        assertNull(result.metadata?.seriesNumber)
    }

    @Test
    fun validateRejectsBlankTitle() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = " ", author = "Author"),
        )

        assertFalse(result.isValid)
        assertEquals("Title is required.", result.error)
    }

    @Test
    fun validateRejectsBlankAuthor() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = " "),
        )

        assertFalse(result.isValid)
        assertEquals("Author is required.", result.error)
    }

    @Test
    fun validateRejectsNumberWithoutSeriesName() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = "Author", seriesNumber = "3"),
        )

        assertFalse(result.isValid)
        assertEquals("Add a series name before setting a number.", result.error)
    }

    @Test
    fun validateRejectsNonPositiveSeriesNumber() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = "Author", seriesName = "Series", seriesNumber = "0"),
        )

        assertFalse(result.isValid)
        assertEquals("Series number must be a positive number.", result.error)
    }

    @Test
    fun fromItemMapsReleaseDateAndCover() {
        val form = MetadataEditMapper.fromItem(
            LibraryItemEntity(
                title = "Title",
                author = "Author",
                releaseDate = "2019-03-14",
                coverUrl = "https://example.test/cover.jpg",
                mediaType = MediaType.EBOOK,
                format = MediaFormat.EPUB,
                source = ContentSource.OPEN_LIBRARY,
            ),
        )

        assertEquals("2019-03-14", form.releaseDate)
        assertEquals("https://example.test/cover.jpg", form.coverUrl)
    }

    @Test
    fun fromItemLeavesUnknownReleaseDateAndCoverBlank() {
        val form = MetadataEditMapper.fromItem(
            LibraryItemEntity(
                title = "Title",
                author = "Author",
                mediaType = MediaType.EBOOK,
                format = MediaFormat.EPUB,
                source = ContentSource.OPEN_LIBRARY,
            ),
        )

        assertEquals("", form.releaseDate)
        assertEquals("", form.coverUrl)
    }

    @Test
    fun validateNormalisesATypedReleaseDate() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = "Author", releaseDate = "14 March 2019"),
        )

        assertTrue(result.isValid)
        assertEquals("2019-03-14", result.metadata?.releaseDate)
    }

    @Test
    fun validateAcceptsAYearAlone() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = "Author", releaseDate = "1979"),
        )

        assertTrue(result.isValid)
        assertEquals("1979", result.metadata?.releaseDate)
    }

    @Test
    fun validateTreatsABlankReleaseDateAsUnknown() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = "Author", releaseDate = "   "),
        )

        assertTrue(result.isValid)
        assertNull(result.metadata?.releaseDate)
    }

    @Test
    fun validateRejectsAnUnreadableReleaseDate() {
        val result = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = "Author", releaseDate = "sometime"),
        )

        assertFalse(result.isValid)
        assertEquals(
            "Release date must be a year, or a date such as 2019-03-14.",
            result.error,
        )
    }

    @Test
    fun validateTrimsCoverUrlAndTreatsBlankAsNoCover() {
        val selected = MetadataEditMapper.validate(
            MetadataEditForm(
                title = "Book",
                author = "Author",
                coverUrl = "  https://example.test/cover.jpg  ",
            ),
        )
        assertEquals("https://example.test/cover.jpg", selected.metadata?.coverUrl)

        val removed = MetadataEditMapper.validate(
            MetadataEditForm(title = "Book", author = "Author", coverUrl = "  "),
        )
        assertNull(removed.metadata?.coverUrl)
    }
}
