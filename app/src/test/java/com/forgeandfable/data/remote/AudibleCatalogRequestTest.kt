package com.forgeandfable.data.remote

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudibleCatalogRequestTest {

    @Test
    fun globalBestsellersOmitsKeywords() {
        val url = buildAudibleCatalogUrl(
            sortBy = "BestSellers",
            limit = 20,
            region = "us",
            keywords = null,
        )

        assertTrue(url.startsWith("https://api.audible.com/1.0/catalog/products?"))
        assertTrue(url.contains("products_sort_by=BestSellers"))
        assertTrue(url.contains("num_results=20"))
        assertFalse(url.contains("keywords="))
    }

    @Test
    fun genreBestsellersIncludesGenreKeywords() {
        val url = buildAudibleCatalogUrl(
            sortBy = "BestSellers",
            limit = 12,
            region = "us",
            keywords = "fantasy",
        )

        assertTrue(url.contains("products_sort_by=BestSellers"))
        assertTrue(url.contains("keywords=fantasy"))
    }

    @Test
    fun highlyRatedUsesAvgRatingSort() {
        val url = buildAudibleCatalogUrl(
            sortBy = "AvgRating",
            limit = 12,
            region = "uk",
            keywords = null,
        )

        assertTrue(url.startsWith("https://api.audible.co.uk/1.0/catalog/products?"))
        assertTrue(url.contains("products_sort_by=AvgRating"))
        assertFalse(url.contains("keywords="))
    }

    @Test
    fun blankKeywordsAreOmitted() {
        val url = buildAudibleCatalogUrl(
            sortBy = "-ReleaseDate",
            limit = 10,
            region = "us",
            keywords = "   ",
        )

        assertTrue(url.contains("products_sort_by=-ReleaseDate"))
        assertFalse(url.contains("keywords="))
    }
}
