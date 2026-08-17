package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.withSourceQuality
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.SourceQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceRecommendationPolicyTest {
    @Test
    fun recommendsHighestConfidenceDownloadableCandidate() {
        val target = item("The Hobbit", "J.R.R. Tolkien", remote = "magnet:?xt=urn:btih:target")
        val exact = item("The Hobbit", "J.R.R. Tolkien", remote = "magnet:?xt=urn:btih:exact")
        val weak = item("Hobbit Collection", "Unknown", remote = "magnet:?xt=urn:btih:weak")
        val recommendation = SourceRecommendationPolicy.recommend(
            target = target,
            sources = listOf(
                SourceResult("Weak source", listOf(weak)),
                SourceResult("Exact source", listOf(exact)),
            ),
            torBoxEnabled = true,
            realDebridEnabled = false,
        )

        assertEquals("The Hobbit", recommendation?.candidate?.title)
        assertEquals("Exact source", recommendation?.source?.scraperName)
        assertTrue(recommendation?.summary?.contains("matching author") == true)
    }

    @Test
    fun doesNotRecommendLowConfidenceCandidate() {
        val target = item("Dune", "Frank Herbert")
        val unrelated = item("Dune Collection", "Unknown", remote = "magnet:?xt=urn:btih:weak")
        assertNull(
            SourceRecommendationPolicy.recommend(
                target,
                listOf(SourceResult("Scraper", listOf(unrelated))),
                torBoxEnabled = true,
                realDebridEnabled = false,
            ),
        )
    }

    @Test
    fun ignoresCandidatesThatActiveProvidersCannotDownload() {
        val target = item("Dune", "Frank Herbert")
        val metadataOnly = item("Dune", "Frank Herbert")
        assertNull(
            SourceRecommendationPolicy.recommend(
                target,
                listOf(SourceResult("Metadata", listOf(metadataOnly))),
                torBoxEnabled = false,
                realDebridEnabled = false,
            ),
        )
    }

    @Test
    fun audiobookRecommendationNeverPromotesAnExactPdfMatch() {
        val target = item("The Hobbit", "J.R.R. Tolkien")
        val pdf = item(
            "The Hobbit",
            "J.R.R. Tolkien",
            remote = "magnet:?xt=urn:btih:illustrated-pdf",
        ).copy(mediaType = MediaType.EBOOK, format = MediaFormat.PDF)

        assertNull(
            SourceRecommendationPolicy.recommend(
                target,
                listOf(SourceResult("Illustrated edition", listOf(pdf))),
                torBoxEnabled = true,
                realDebridEnabled = false,
            ),
        )
    }

    @Test
    fun streamRankingKeepsDirectStreamableCandidateThatCannotDownload() {
        val target = item("Dune", "Frank Herbert")
        val direct = item(
            "Dune",
            "Frank Herbert",
            remote = "https://audio.example/dune.m4b",
        )

        val ranked = AudiobookSourceActionPolicy.recommendedPlaybackCandidates(
            target,
            listOf(SourceResult("Direct", listOf(direct))),
        )

        assertEquals(listOf(direct), ranked)
        assertNull(
            SourceRecommendationPolicy.recommend(
                target,
                listOf(SourceResult("Direct", listOf(direct))),
                torBoxEnabled = false,
                realDebridEnabled = false,
            ),
        )
    }

    @Test
    fun returnsTheExactCandidateInstanceSelectedByRanking() {
        val target = item("Dune", "Frank Herbert")
        val rankedWinner = item("Dune", "Frank Herbert", remote = "magnet:?xt=urn:btih:winner")

        val recommendation = SourceRecommendationPolicy.recommend(
            target,
            listOf(SourceResult("Scraper", listOf(rankedWinner))),
            torBoxEnabled = true,
            realDebridEnabled = false,
        )

        assertSame(rankedWinner, recommendation?.candidate)
    }

    @Test
    fun summaryIncludesProviderQualityWhenPresent() {
        val target = item("Dune", "Frank Herbert", remote = "magnet:?xt=urn:btih:target")
        val candidate = item("Dune", "Frank Herbert", remote = "magnet:?xt=urn:btih:hq").withSourceQuality(
            SourceQuality.parse(scoreRaw = "96", tierRaw = "HQ"),
        )

        val recommendation = SourceRecommendationPolicy.recommend(
            target = target,
            sources = listOf(SourceResult("Scraper", listOf(candidate))),
            torBoxEnabled = true,
            realDebridEnabled = false,
        )

        assertTrue(recommendation?.summary?.contains("HQ · 96") == true)
    }

    private fun item(title: String, author: String, remote: String? = null): LibraryItemEntity =
        LibraryItemEntity(
            title = title,
            author = author,
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.CUSTOM_SCRAPER,
            sourceId = title.lowercase().replace(" ", "-") + (remote ?: ""),
            remoteUrl = remote,
        )
}
