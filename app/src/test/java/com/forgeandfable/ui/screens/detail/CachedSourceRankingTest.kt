package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.DebridCacheAvailability
import com.forgeandfable.domain.player.DebridCacheHints
import com.forgeandfable.domain.player.DebridCacheState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ranking must prefer a source the provider already holds.
 *
 * An uncached magnet costs the same multi-minute provider download whether the
 * user goes on to stream it or download it, so this is not a small tiebreak —
 * it is the difference between playing now and waiting.
 */
class CachedSourceRankingTest {

    @Test
    fun cachedSourceOutranksAnUncachedExactTitleMatch() {
        val target = item("The Hobbit", "J.R.R. Tolkien", magnet = "target")
        val uncachedExact = item("The Hobbit", "J.R.R. Tolkien", magnet = "uncached")
        val cachedNear = item("The Hobbit (Unabridged)", "J.R.R. Tolkien", magnet = "cached")

        val recommendation = SourceRecommendationPolicy.recommend(
            target = target,
            sources = listOf(SourceResult("Scraper", listOf(uncachedExact, cachedNear))),
            torBoxEnabled = true,
            realDebridEnabled = false,
            cacheAvailability = availability(
                "cached" to true,
                "uncached" to false,
            ),
        )

        // Without cache-first ordering the exact-title match wins on score
        // alone, which is exactly how an uncached torrent got recommended.
        assertEquals("The Hobbit (Unabridged)", recommendation?.candidate?.title)
        assertEquals(DebridCacheState.CACHED, recommendation?.cacheState)
    }

    @Test
    fun unknownOutranksKnownUncached() {
        val target = item("Dune", "Frank Herbert", magnet = "target")
        val unknown = item("Dune", "Frank Herbert", magnet = "unknown")
        val uncached = item("Dune", "Frank Herbert", magnet = "uncached")

        val ranked = SourceRecommendationPolicy.rankedCandidates(
            target = target,
            sources = listOf(SourceResult("Scraper", listOf(uncached, unknown))),
            torBoxEnabled = true,
            realDebridEnabled = false,
            cacheAvailability = availability("uncached" to false),
        )

        // An unanswered source might be instant; a known-uncached one will not be.
        assertEquals("magnet:?xt=urn:btih:unknown", ranked.first().second.remoteUrl)
    }

    @Test
    fun scoreStillDecidesBetweenTwoEquallyCachedSources() {
        val target = item("Dune", "Frank Herbert", magnet = "target")
        val exact = item("Dune", "Frank Herbert", magnet = "exact")
        val looser = item("Dune Messiah", "Frank Herbert", magnet = "looser")

        val ranked = SourceRecommendationPolicy.rankedCandidates(
            target = target,
            sources = listOf(SourceResult("Scraper", listOf(looser, exact))),
            torBoxEnabled = true,
            realDebridEnabled = false,
            cacheAvailability = availability("exact" to true, "looser" to true),
        )

        // Cache state is a primary key, not a replacement for relevance.
        assertEquals("Dune", ranked.first().second.title)
    }

    @Test
    fun notCachedIsStatedInTheRecommendationSummary() {
        val target = item("The Hobbit", "J.R.R. Tolkien", magnet = "target")
        val only = item("The Hobbit", "J.R.R. Tolkien", magnet = "only")

        val recommendation = SourceRecommendationPolicy.recommend(
            target = target,
            sources = listOf(SourceResult("Scraper", listOf(only))),
            torBoxEnabled = true,
            realDebridEnabled = false,
            cacheAvailability = availability("only" to false),
        )

        // Previously filtered out of the summary, so an uncached pick looked
        // identical to an instant one until the user tapped it.
        assertTrue(
            "summary was: ${recommendation?.summary}",
            recommendation?.summary?.contains("Not cached") == true,
        )
        assertEquals(DebridCacheState.NOT_CACHED, recommendation?.cacheState)
    }

    @Test
    fun cachedSummaryStillSaysSo() {
        val target = item("The Hobbit", "J.R.R. Tolkien", magnet = "target")
        val only = item("The Hobbit", "J.R.R. Tolkien", magnet = "only")

        val recommendation = SourceRecommendationPolicy.recommend(
            target = target,
            sources = listOf(SourceResult("Scraper", listOf(only))),
            torBoxEnabled = true,
            realDebridEnabled = false,
            cacheAvailability = availability("only" to true),
        )

        assertTrue(recommendation?.summary?.contains("Cached") == true)
    }

    @Test
    fun withoutAnyCacheAnswersRankingIsUnchanged() {
        val target = item("Dune", "Frank Herbert", magnet = "target")
        val exact = item("Dune", "Frank Herbert", magnet = "exact")
        val weak = item("Dune Messiah", "Frank Herbert", magnet = "weak")

        val ranked = SourceRecommendationPolicy.rankedCandidates(
            target = target,
            sources = listOf(SourceResult("Scraper", listOf(weak, exact))),
            torBoxEnabled = true,
            realDebridEnabled = false,
        )

        // Every candidate is UNKNOWN, so they tie on the cache key and score decides.
        assertEquals("Dune", ranked.first().second.title)
    }

    @Test
    fun abandonedPreparationRowIsOnlyDeletedWhenPreparationCreatedIt() {
        val bare = item("Dune", "Frank Herbert", magnet = "bare")

        assertTrue(
            BookDetailStreamPreparePersistence.shouldDeleteOnAbandon(
                item = bare,
                insertedByPreparation = true,
            ),
        )
        // A row the user saved themselves is never ours to remove.
        assertFalse(
            BookDetailStreamPreparePersistence.shouldDeleteOnAbandon(
                item = bare,
                insertedByPreparation = false,
            ),
        )
        // Nor is one that has since acquired a download of its own.
        assertFalse(
            BookDetailStreamPreparePersistence.shouldDeleteOnAbandon(
                item = bare.copy(downloadStatus = DownloadStatus.DOWNLOADING),
                insertedByPreparation = true,
            ),
        )
        assertFalse(
            BookDetailStreamPreparePersistence.shouldDeleteOnAbandon(
                item = bare.copy(localFilePath = "/data/books/dune.m4b"),
                insertedByPreparation = true,
            ),
        )
    }

    private fun availability(vararg entries: Pair<String, Boolean>): DebridCacheAvailability =
        DebridCacheAvailability.of(
            entries.associate { (key, cached) ->
                "magnet:?xt=urn:btih:$key" to DebridCacheHints(torBox = cached)
            },
        )

    private fun item(
        title: String,
        author: String,
        magnet: String,
    ): LibraryItemEntity = LibraryItemEntity(
        title = title,
        author = author,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "$title-$magnet",
        remoteUrl = "magnet:?xt=urn:btih:$magnet",
    )
}
