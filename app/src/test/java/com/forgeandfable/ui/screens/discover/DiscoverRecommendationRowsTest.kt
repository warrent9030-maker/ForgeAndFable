package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscoverRecommendationRowsTest {

    @Test
    fun buildsRecommendedAndMoreLikeCopyFromTasteProfile() {
        val profile = DiscoverTasteProfile(
            topGenres = listOf("Fantasy", "Science Fiction"),
            topAuthors = listOf("Brandon Sanderson", "Andy Weir"),
            seriesInProgress = listOf(
                DiscoverSeriesHint(seriesName = "Stormlight Archive", highestOwnedNumber = 2.0),
            ),
        )

        val plan = resolveDiscoverPersonalization(profile)

        assertEquals("Fantasy", plan.recommendedGenre)
        assertEquals("Because you like Fantasy", plan.recommendedTitle)
        assertEquals("Brandon Sanderson", plan.moreLikeAuthor)
        assertEquals("More from Brandon Sanderson", plan.moreLikeTitle)
        assertEquals("Stormlight Archive", plan.continueSeriesName)
        assertEquals("Continue Stormlight Archive", plan.continueSeriesTitle)
    }

    @Test
    fun emptyProfileYieldsNoPersonalization() {
        val plan = resolveDiscoverPersonalization(DiscoverTasteProfile())
        assertNull(plan.recommendedGenre)
        assertNull(plan.recommendedTitle)
        assertNull(plan.moreLikeAuthor)
        assertNull(plan.continueSeriesName)
        assertEquals(false, plan.hasPersonalization)
    }

    @Test
    fun excludeLibraryOwnedDropsMatchingSourceAndTitleAuthor() {
        val library = listOf(
            LibraryItemEntity(
                title = "Dune",
                author = "Frank Herbert",
                mediaType = MediaType.AUDIOBOOK,
                format = MediaFormat.M4B,
                source = ContentSource.AUDIBLE,
                sourceId = "B002V1OF70",
            ),
        )
        val candidates = listOf(
            LibraryItemEntity(
                title = "Dune",
                author = "Frank Herbert",
                mediaType = MediaType.AUDIOBOOK,
                format = MediaFormat.M4B,
                source = ContentSource.AUDIBLE,
                sourceId = "B002V1OF70",
            ),
            LibraryItemEntity(
                title = "Dune Messiah",
                author = "Frank Herbert",
                mediaType = MediaType.AUDIOBOOK,
                format = MediaFormat.M4B,
                source = ContentSource.AUDIBLE,
                sourceId = "OTHER",
            ),
        )

        val filtered = excludeLibraryOwned(candidates, library)
        assertEquals(listOf("Dune Messiah"), filtered.map { it.title })
    }
}
