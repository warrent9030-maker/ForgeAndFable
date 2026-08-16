package com.forgeandfable.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceQualityTest {

    @Test
    fun parseIgnoresBlankAndUnreliableValues() {
        assertNull(SourceQuality.parse(scoreRaw = null, tierRaw = null))
        assertNull(SourceQuality.parse(scoreRaw = " ", tierRaw = ""))
        assertNull(SourceQuality.parse(scoreRaw = "unknown", tierRaw = "https://cdn.example/q"))
        assertNull(SourceQuality.parse(scoreRaw = "1000", tierRaw = "84"))
    }

    @Test
    fun parseAcceptsPercentagesFractionsAndHundredScale() {
        assertEquals(84, SourceQuality.parse(scoreRaw = "84", tierRaw = null)?.score)
        assertEquals(84, SourceQuality.parse(scoreRaw = "84%", tierRaw = null)?.score)
        assertEquals(80, SourceQuality.parse(scoreRaw = "8/10", tierRaw = null)?.score)
        assertEquals(84, SourceQuality.parse(scoreRaw = "8.4", tierRaw = null)?.score)
        assertEquals(10, SourceQuality.parse(scoreRaw = "10", tierRaw = null)?.score)
    }

    @Test
    fun parseKeepsAProviderTierLabel() {
        val quality = SourceQuality.parse(scoreRaw = null, tierRaw = "  HQ  ")
        assertEquals("HQ", quality?.tier)
        assertNull(quality?.score)
    }

    @Test
    fun displayLabelPrefersTierAndScoreTogether() {
        assertEquals(
            "Standard · 84",
            SourceQuality.parse(scoreRaw = "84", tierRaw = "Standard")?.displayLabel(),
        )
        assertEquals("HQ", SourceQuality.parse(scoreRaw = null, tierRaw = "HQ")?.displayLabel())
        assertEquals("Score 84", SourceQuality.parse(scoreRaw = "84", tierRaw = null)?.displayLabel())
    }

    @Test
    fun rankingBoostIsATiebreakerNotATitleMatch() {
        val high = SourceQuality.parse(scoreRaw = "96", tierRaw = "HQ")!!
        val low = SourceQuality.parse(scoreRaw = "12", tierRaw = "CAM")!!
        val none = SourceQuality.parse(scoreRaw = null, tierRaw = null)

        assertTrue(high.rankingBoost() in 1..24)
        assertTrue(high.rankingBoost() > low.rankingBoost())
        assertEquals(0, none?.rankingBoost() ?: 0)
        // Exact-title credit in SourceTrustMapper is 120; quality must stay well below that.
        assertTrue(high.rankingBoost() < 40)
    }

    @Test
    fun comparePrefersAHigherScoreThenAHigherTier() {
        val betterScore = SourceQuality.parse(scoreRaw = "90", tierRaw = "Standard")
        val worseScore = SourceQuality.parse(scoreRaw = "40", tierRaw = "HQ")
        assertTrue(SourceQuality.compare(betterScore, worseScore) > 0)

        val hq = SourceQuality.parse(scoreRaw = null, tierRaw = "HQ")
        val standard = SourceQuality.parse(scoreRaw = null, tierRaw = "Standard")
        assertTrue(SourceQuality.compare(hq, standard) > 0)

        assertTrue(SourceQuality.compare(betterScore, null) > 0)
        assertEquals(0, SourceQuality.compare(null, null))
    }
}
