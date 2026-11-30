package com.forgeandfable.domain.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterResolutionPolicyTest {

    private fun resolved(
        persisted: List<PlayerChapter> = emptyList(),
        provider: List<PlayerChapter> = emptyList(),
        container: List<PlayerChapter> = emptyList(),
        bookDurationMs: Long = 0L,
    ) = ChapterResolutionPolicy.resolve(persisted, provider, container, bookDurationMs)

    @Test
    fun `provider metadata supplies the chapter list for a stream`() {
        val provider = listOf(
            PlayerChapter("Opening Credits", 0L, 20_000L),
            PlayerChapter("The Long Walk", 20_000L, 900_000L),
            PlayerChapter("Home", 900_000L, 1_200_000L),
        )

        val result = resolved(provider = provider, bookDurationMs = 1_200_000L)

        assertEquals(ChapterOrigin.PROVIDER, result.origin)
        assertEquals(listOf("Opening Credits", "The Long Walk", "Home"), result.chapters.map { it.title })
        assertEquals(listOf(0L, 20_000L, 900_000L), result.chapters.map { it.startMs })
    }

    @Test
    fun `provider chapters missing an end take the next chapter's start`() {
        val provider = listOf(
            PlayerChapter("One", 0L),
            PlayerChapter("Two", 60_000L),
        )

        val result = resolved(provider = provider, bookDurationMs = 120_000L)

        assertEquals(60_000L, result.chapters.first().endMs)
        assertNull(result.chapters.last().endMs)
    }

    @Test
    fun `provider chapters are sorted by start offset before use`() {
        val provider = listOf(
            PlayerChapter("Two", 60_000L, 120_000L),
            PlayerChapter("One", 0L, 60_000L),
        )

        val result = resolved(provider = provider, bookDurationMs = 120_000L)

        assertEquals(listOf("One", "Two"), result.chapters.map { it.title })
    }

    @Test
    fun `container chapters are used when the provider has none`() {
        val container = listOf(
            PlayerChapter("Chapter 1", 0L, 300_000L),
            PlayerChapter("Chapter 2", 300_000L, 600_000L),
        )

        val result = resolved(container = container, bookDurationMs = 600_000L)

        assertEquals(ChapterOrigin.CONTAINER, result.origin)
        assertEquals(2, result.chapters.size)
        assertEquals("Chapter 2", result.chapters[1].title)
    }

    @Test
    fun `neither source has chapters so the book is one whole-book chapter`() {
        val result = resolved(bookDurationMs = 4_500_000L)

        assertEquals(ChapterOrigin.WHOLE_BOOK, result.origin)
        assertEquals(1, result.chapters.size)
        assertEquals(ChapterResolutionPolicy.WHOLE_BOOK_TITLE, result.chapters.single().title)
        assertEquals(0L, result.chapters.single().startMs)
        assertEquals(4_500_000L, result.chapters.single().endMs)
    }

    @Test
    fun `whole-book chapter waits for a known duration`() {
        val result = resolved(bookDurationMs = 0L)

        assertEquals(ChapterOrigin.WHOLE_BOOK, result.origin)
        assertTrue(result.chapters.isEmpty())
    }

    @Test
    fun `stored chapters win over provider and container`() {
        val stored = listOf(PlayerChapter("Stored", 0L, 500L))

        val result = resolved(
            persisted = stored,
            provider = listOf(PlayerChapter("Provider One", 0L), PlayerChapter("Provider Two", 500L)),
            container = listOf(PlayerChapter("Container", 0L)),
            bookDurationMs = 1_000L,
        )

        assertEquals(ChapterOrigin.PERSISTED, result.origin)
        assertEquals(listOf("Stored"), result.chapters.map { it.title })
    }

    @Test
    fun `multipart book with unknown part durations publishes no chapter list`() {
        val provider = listOf(
            PlayerChapter("One", 0L, 60_000L),
            PlayerChapter("Two", 60_000L, 120_000L),
        )

        val unknownParts = ChapterResolutionPolicy.resolve(
            persisted = emptyList(),
            provider = provider,
            container = emptyList(),
            bookDurationMs = 120_000L,
            bookTimelineKnown = false,
        )
        assertTrue(unknownParts.chapters.isEmpty())
        assertTrue(
            "no seekable timeline means no skip buttons",
            ChapterResolutionPolicy.resolve(
                persisted = provider,
                provider = emptyList(),
                container = emptyList(),
                bookDurationMs = 120_000L,
                bookTimelineKnown = false,
            ).chapters.isEmpty(),
        )

        val knownParts = ChapterResolutionPolicy.resolve(
            persisted = emptyList(),
            provider = provider,
            container = emptyList(),
            bookDurationMs = 120_000L,
            bookTimelineKnown = true,
        )
        assertEquals(ChapterOrigin.PROVIDER, knownParts.origin)
        assertEquals(2, knownParts.chapters.size)
    }

    @Test
    fun `provider data that cannot be a timeline falls through`() {
        val single = listOf(PlayerChapter("Only Track", 0L, 100L))
        assertEquals(ChapterOrigin.CONTAINER, resolved(provider = single, container = listOf(
            PlayerChapter("Container One", 0L),
            PlayerChapter("Container Two", 100L),
        )).origin)

        val offsetForAnotherEdition = listOf(
            PlayerChapter("One", 900_000L),
            PlayerChapter("Two", 1_000_000L),
        )
        val result = resolved(provider = offsetForAnotherEdition, bookDurationMs = 1_200_000L)
        assertEquals(ChapterOrigin.WHOLE_BOOK, result.origin)
        assertEquals(1, result.chapters.size)
    }
}
