package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridCacheAvailabilityTest {

    @Test
    fun liveAnswerOverridesTheDescriptionHint() {
        val candidate = item(description = "TorBox cached • 1.2 GB")
        val availability = DebridCacheAvailability.of(
            mapOf(MAGNET to DebridCacheHints(torBox = false)),
        )

        // The scraper claimed cached; the provider says otherwise. The provider wins.
        assertEquals(
            DebridCacheState.NOT_CACHED,
            availability.stateFor(candidate, torBoxEnabled = true, realDebridEnabled = false),
        )
    }

    @Test
    fun descriptionStillSpeaksForAProviderTheProbeDidNotAnswerFor() {
        val candidate = item(description = "Real-Debrid cached")
        val availability = DebridCacheAvailability.of(
            mapOf(MAGNET to DebridCacheHints(torBox = false)),
        )

        assertEquals(
            DebridCacheState.CACHED,
            availability.stateFor(candidate, torBoxEnabled = true, realDebridEnabled = true),
        )
    }

    @Test
    fun aFailedLookupReadsAsUnknownNotUncached() {
        // The probe drops failures rather than recording false, so a provider
        // that could not be reached must never bury an otherwise good source.
        val candidate = item(description = "")
        assertEquals(
            DebridCacheState.UNKNOWN,
            DebridCacheAvailability.EMPTY
                .stateFor(candidate, torBoxEnabled = true, realDebridEnabled = false),
        )
    }

    @Test
    fun uncachedRequiresEveryEnabledProviderToHaveAnswered() {
        val candidate = item(description = "")
        val availability = DebridCacheAvailability.of(
            mapOf(MAGNET to DebridCacheHints(torBox = false)),
        )

        // TorBox said no, Real-Debrid never answered: still unknown overall,
        // because Real-Debrid might yet serve it instantly.
        assertEquals(
            DebridCacheState.UNKNOWN,
            availability.stateFor(candidate, torBoxEnabled = true, realDebridEnabled = true),
        )
        // With only TorBox enabled, that single "no" is the whole answer.
        assertEquals(
            DebridCacheState.NOT_CACHED,
            availability.stateFor(candidate, torBoxEnabled = true, realDebridEnabled = false),
        )
    }

    @Test
    fun nonMagnetSourcesAreNotApplicableRatherThanUncached() {
        val direct = item(description = "", remote = "https://example.test/book.m4b")
        assertEquals(
            DebridCacheState.NOT_APPLICABLE,
            DebridCacheAvailability.EMPTY
                .stateFor(direct, torBoxEnabled = true, realDebridEnabled = false),
        )
    }

    @Test
    fun waitRankPutsInstantSourcesFirstAndKnownUncachedLast() {
        assertEquals(DebridCacheState.CACHED.waitRank, DebridCacheState.NOT_APPLICABLE.waitRank)
        assertTrue(DebridCacheState.CACHED.waitRank < DebridCacheState.UNKNOWN.waitRank)
        assertTrue(DebridCacheState.UNKNOWN.waitRank < DebridCacheState.NOT_CACHED.waitRank)
    }

    @Test
    fun cacheBoostIsScoredOnceEvenWhenCachedOnBothProviders() {
        val both = DebridCacheHints(torBox = true, realDebrid = true)
        val one = DebridCacheHints(torBox = true)

        // Cached on two providers starts no faster than cached on one, so it
        // must not outrank a single-provider hit by twice the margin.
        assertEquals(
            one.cacheScoreBoost(torBoxEnabled = true, realDebridEnabled = true),
            both.cacheScoreBoost(torBoxEnabled = true, realDebridEnabled = true),
        )
        assertEquals(
            DebridCacheHints.CACHE_SCORE_BOOST,
            both.cacheScoreBoost(torBoxEnabled = true, realDebridEnabled = true),
        )
    }

    @Test
    fun mergeKeepsEarlierAnswersAnAlaterPartialProbeDidNotCover() {
        val first = DebridCacheAvailability.of(mapOf(MAGNET to DebridCacheHints(torBox = true)))
        val second = DebridCacheAvailability.of(
            mapOf("magnet:?xt=urn:btih:other" to DebridCacheHints(torBox = false)),
        )
        val merged = first + second

        assertEquals(
            DebridCacheState.CACHED,
            merged.stateFor(item(""), torBoxEnabled = true, realDebridEnabled = false),
        )
    }

    private companion object {
        const val MAGNET = "magnet:?xt=urn:btih:abc123"
    }

    private fun item(
        description: String,
        remote: String? = MAGNET,
    ): LibraryItemEntity = LibraryItemEntity(
        title = "The Hobbit",
        author = "J.R.R. Tolkien",
        description = description,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "hobbit",
        remoteUrl = remote,
    )
}
