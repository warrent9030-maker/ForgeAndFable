package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverLandingContentTest {

    @Test
    fun resolvesAudiobookRowsWhenFilterIsAudiobooks() {
        val audioPopular = listOf(item("Audio Hit", MediaType.AUDIOBOOK))
        val ebookPopular = listOf(item("Ebook Hit", MediaType.EBOOK))
        val audioNew = listOf(item("Audio New", MediaType.AUDIOBOOK))
        val ebookNew = listOf(item("Ebook New", MediaType.EBOOK))
        val audioRated = listOf(item("Audio Rated", MediaType.AUDIOBOOK))
        val recommended = listOf(item("Rec", MediaType.AUDIOBOOK))

        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.AUDIOBOOKS,
            audiobookPopular = audioPopular,
            ebookPopular = ebookPopular,
            audiobookNewReleases = audioNew,
            ebookNewReleases = ebookNew,
            audiobookHighlyRated = audioRated,
            recommended = recommended,
            personalization = DiscoverPersonalizationPlan(
                recommendedGenre = "Fantasy",
                recommendedTitle = "Because you like Fantasy",
            ),
        )

        assertEquals(audioPopular, rows.popular)
        assertEquals(audioNew, rows.newReleases)
        assertEquals(audioRated, rows.highlyRated)
        assertEquals(recommended, rows.recommended)
        assertEquals("Popular Audiobooks", rows.popularTitle)
        assertEquals("Because you like Fantasy", rows.recommendedTitle)
        assertEquals("Search audiobooks…", rows.searchPlaceholder)
    }

    @Test
    fun resolvesEbookRowsWhenFilterIsEbooks() {
        val audioPopular = listOf(item("Audio Hit", MediaType.AUDIOBOOK))
        val ebookPopular = listOf(item("Ebook Hit", MediaType.EBOOK))
        val audioNew = listOf(item("Audio New", MediaType.AUDIOBOOK))
        val ebookNew = listOf(item("Ebook New", MediaType.EBOOK))
        val ebookRated = listOf(item("Ebook Rated", MediaType.EBOOK))

        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.EBOOKS,
            audiobookPopular = audioPopular,
            ebookPopular = ebookPopular,
            audiobookNewReleases = audioNew,
            ebookNewReleases = ebookNew,
            ebookHighlyRated = ebookRated,
        )

        assertEquals(ebookPopular, rows.popular)
        assertEquals(ebookNew, rows.newReleases)
        assertEquals(ebookRated, rows.highlyRated)
        assertEquals("Popular Ebooks", rows.popularTitle)
        assertEquals("Search ebooks…", rows.searchPlaceholder)
    }

    @Test
    fun offlineAudiobookCatalogueRetitlesPopularAsOfflineSuggestions() {
        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.AUDIOBOOKS,
            audiobookPopular = listOf(item("Sample", MediaType.AUDIOBOOK)),
            ebookPopular = emptyList(),
            audiobookNewReleases = emptyList(),
            ebookNewReleases = emptyList(),
            audiobookCatalogueOffline = true,
        )

        assertEquals(OFFLINE_SUGGESTIONS_TITLE, rows.popularTitle)
        assertTrue(rows.catalogueOffline)
    }

    @Test
    fun offlineFlagOnlyAppliesToItsOwnFilter() {
        val rows = resolveDiscoverLandingRows(
            filter = SearchMediaFilter.EBOOKS,
            audiobookPopular = emptyList(),
            ebookPopular = listOf(item("Live", MediaType.EBOOK)),
            audiobookNewReleases = emptyList(),
            ebookNewReleases = emptyList(),
            audiobookCatalogueOffline = true,
        )

        assertEquals("Popular Ebooks", rows.popularTitle)
        assertFalse(rows.catalogueOffline)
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
