package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class DiscoverLandingContentTest {

    @Test
    fun resolvesAudiobookRowsWhenFilterIsAudiobooks() {
        val audioPopular = listOf(item("Audio Hit", MediaType.AUDIOBOOK))
        val ebookPopular = listOf(item("Ebook Hit", MediaType.EBOOK))
        val audioNew = listOf(item("Audio New", MediaType.AUDIOBOOK))
        val ebookNew = listOf(item("Ebook New", MediaType.EBOOK))

        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.AUDIOBOOKS,
            audiobookPopular = audioPopular,
            ebookPopular = ebookPopular,
            audiobookNewReleases = audioNew,
            ebookNewReleases = ebookNew,
        )

        assertEquals(audioPopular, rows.popular)
        assertEquals(audioNew, rows.newReleases)
        assertEquals("Popular Audiobooks", rows.popularTitle)
        assertEquals("Search audiobooks…", rows.searchPlaceholder)
    }

    @Test
    fun resolvesEbookRowsWhenFilterIsEbooks() {
        val audioPopular = listOf(item("Audio Hit", MediaType.AUDIOBOOK))
        val ebookPopular = listOf(item("Ebook Hit", MediaType.EBOOK))
        val audioNew = listOf(item("Audio New", MediaType.AUDIOBOOK))
        val ebookNew = listOf(item("Ebook New", MediaType.EBOOK))

        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.EBOOKS,
            audiobookPopular = audioPopular,
            ebookPopular = ebookPopular,
            audiobookNewReleases = audioNew,
            ebookNewReleases = ebookNew,
        )

        assertEquals(ebookPopular, rows.popular)
        assertEquals(ebookNew, rows.newReleases)
        assertEquals("Popular Ebooks", rows.popularTitle)
        assertEquals("Search ebooks…", rows.searchPlaceholder)
    }

    private fun item(title: String, mediaType: MediaType): LibraryItemEntity =
        LibraryItemEntity(
            title = title,
            author = "Author",
            mediaType = mediaType,
            format = if (mediaType == MediaType.AUDIOBOOK) MediaFormat.M4B else MediaFormat.EPUB,
            source = if (mediaType == MediaType.AUDIOBOOK) {
                ContentSource.AUDIBLE
            } else {
                ContentSource.OPEN_LIBRARY
            },
            sourceId = title,
        )
}
