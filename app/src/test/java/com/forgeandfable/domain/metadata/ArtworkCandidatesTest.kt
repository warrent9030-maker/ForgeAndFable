package com.forgeandfable.domain.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkCandidatesTest {

    @Test
    fun `puts the current cover first so the user sees what is being replaced`() {
        val candidates = ArtworkCandidates.build(
            currentUrl = "https://example.test/current.jpg",
            providerUrls = listOf("https://example.test/other.jpg" to "Audible"),
        )

        assertEquals("https://example.test/current.jpg", candidates.first().url)
        assertEquals(ArtworkOrigin.CURRENT, candidates.first().origin)
    }

    @Test
    fun `labels a local current cover as a local file`() {
        val candidates = ArtworkCandidates.build(currentUrl = "file:///data/artwork/cover-1.jpg")

        assertEquals(ArtworkOrigin.LOCAL_FILE, candidates.single().origin)
    }

    @Test
    fun `keeps provider order and carries the provider name`() {
        val candidates = ArtworkCandidates.build(
            currentUrl = null,
            providerUrls = listOf(
                "https://example.test/a.jpg" to "Audible",
                "https://example.test/b.jpg" to "Open Library",
            ),
        )

        assertEquals(listOf("Audible", "Open Library"), candidates.map { it.label })
        assertTrue(candidates.all { it.origin == ArtworkOrigin.PROVIDER })
    }

    @Test
    fun `de-duplicates the same image offered by several providers`() {
        val shared = "https://example.test/same.jpg"
        val candidates = ArtworkCandidates.build(
            currentUrl = shared,
            providerUrls = listOf(shared to "Audible", shared to "Open Library"),
        )

        assertEquals(1, candidates.size)
        // The earliest entry wins, so the strip still opens on "Current".
        assertEquals(ArtworkOrigin.CURRENT, candidates.single().origin)
    }

    @Test
    fun `drops blank urls rather than offering an empty tile`() {
        val candidates = ArtworkCandidates.build(
            currentUrl = "   ",
            providerUrls = listOf("" to "Audible", "https://example.test/a.jpg" to "Audible"),
        )

        assertEquals(listOf("https://example.test/a.jpg"), candidates.map { it.url })
    }

    @Test
    fun `recognises only file scheme urls as local`() {
        assertTrue(ArtworkCandidates.isLocal("file:///data/artwork/cover.jpg"))
        assertFalse(ArtworkCandidates.isLocal("https://example.test/cover.jpg"))
        assertFalse(ArtworkCandidates.isLocal("content://media/1"))
        assertFalse(ArtworkCandidates.isLocal(null))
    }
}
