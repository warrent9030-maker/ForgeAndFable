package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoverSearchRankerTest {

    @Test
    fun mistbornTitleMatchRanksAboveUnrelatedAudiobooks() {
        val unrelatedMist = item(title = "A Court of Mist and Fury", sourceId = "mist")
        val unrelatedBestie = item(title = "Be Your Own Bestie", sourceId = "bestie")
        val mistborn = item(title = "Mistborn", sourceId = "mistborn")

        val result = DiscoverSearchRanker.rank(
            query = "mistborn",
            items = listOf(unrelatedMist, unrelatedBestie, mistborn),
        )

        assertEquals(listOf(mistborn, unrelatedMist, unrelatedBestie), result)
    }

    @Test
    fun normalizesCasePunctuationAndSpacingForStrongTitleMatches() {
        val exact = item(title = "  MISTBORN! ", sourceId = "exact")
        val startsWith = item(title = "MISTBORN: The Final Empire", sourceId = "starts")
        val phrase = item(title = "The Final Empire: Mistborn", sourceId = "phrase")
        val unrelated = item(title = "A Court of Mist and Fury", sourceId = "unrelated")

        val result = DiscoverSearchRanker.rank(
            query = " mistborn ",
            items = listOf(unrelated, phrase, startsWith, exact),
        )

        assertEquals(listOf(exact, startsWith, phrase, unrelated), result)
    }

    @Test
    fun relevanceDominatesMediaType() {
        val ebookTitleMatch = item(
            title = "Mistborn",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "ebook",
        )
        val audiobookNonMatch = item(title = "A Court of Mist and Fury", sourceId = "audio")

        val result = DiscoverSearchRanker.rank(
            query = "mistborn",
            items = listOf(audiobookNonMatch, ebookTitleMatch),
        )

        assertEquals(listOf(ebookTitleMatch, audiobookNonMatch), result)
    }

    @Test
    fun sameRelevanceBucketPrefersAudiobooksThenAlphabeticalTitle() {
        val ebookA = item(
            title = "Alpha",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "ebook-alpha",
        )
        val audiobookB = item(title = "Beta", sourceId = "audio-beta")
        val audiobookA = item(title = "Alpha", sourceId = "audio-alpha")

        val result = DiscoverSearchRanker.rank(
            query = "not present",
            items = listOf(ebookA, audiobookB, audiobookA),
        )

        assertEquals(listOf(audiobookA, audiobookB, ebookA), result)
    }

    @Test
    fun authorMatchesRankAfterWeakTitleContains() {
        val authorMatch = item(title = "Unrelated", author = "Mistborn Scholar", sourceId = "author")
        val weakTitleMatch = item(title = "The Supermistborn Archive", sourceId = "weak")
        val nonMatch = item(title = "Another Book", sourceId = "none")

        val result = DiscoverSearchRanker.rank(
            query = "mistborn",
            items = listOf(nonMatch, authorMatch, weakTitleMatch),
        )

        assertEquals(listOf(weakTitleMatch, authorMatch, nonMatch), result)
    }

    @Test
    fun harryPotterQueryPrefersCanonicalCoveredRowlingBookOverTriviaAndPosters() {
        val poster = item(
            title = "Harry Potter and the Sorcerer's Stone Poster Kit",
            author = "Unknown Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "poster",
            coverUrl = null,
        )
        val trivia = item(
            title = "Harry Potter and the Sorcerer's Stone Trivia",
            author = "Trivia Press",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = "trivia",
            coverUrl = "https://example.com/trivia.jpg",
        )
        val canonical = item(
            title = "Harry Potter and the Sorcerer's Stone",
            author = "J. K. Rowling",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = "canonical",
            coverUrl = "https://example.com/canonical.jpg",
        )

        val result = DiscoverSearchRanker.rank(
            query = "Harry potter sorcerer",
            items = listOf(poster, trivia, canonical),
        )

        assertEquals(listOf(canonical, trivia, poster), result)
    }

    @Test
    fun harryPotterSorcererQueryRanksPhilosopherStoneRowlingBookAboveSoundtrackAndKit() {
        val soundtrack = item(
            title = "Harry Potter and Sorcerer Stone Soundtrack",
            author = "Various Artists",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "soundtrack",
            coverUrl = "https://example.com/soundtrack.jpg",
        )
        val kit = item(
            title = "Harry Potter Sorcerer Stone Kit",
            author = "Delta Education",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "kit",
            coverUrl = "https://example.com/kit.jpg",
        )
        val canonical = item(
            title = "Harry Potter and the Philosopher Stone",
            author = "J. K. Rowling",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.OPEN_LIBRARY,
            sourceId = "canonical",
            coverUrl = "https://example.com/canonical.jpg",
        )

        val result = DiscoverSearchRanker.rank(
            query = "Harry potter sorcerer",
            items = listOf(soundtrack, kit, canonical),
        )

        assertEquals(canonical, result.first())
        assertTrue(result.indexOf(canonical) < result.indexOf(soundtrack))
        assertTrue(result.indexOf(canonical) < result.indexOf(kit))
    }

    private fun item(
        title: String,
        author: String = "Author",
        mediaType: MediaType = MediaType.AUDIOBOOK,
        format: MediaFormat = MediaFormat.MP3,
        source: ContentSource = ContentSource.AUDIBLE,
        sourceId: String,
        coverUrl: String? = null,
    ) = LibraryItemEntity(
        title = title,
        author = author,
        mediaType = mediaType,
        format = format,
        source = source,
        sourceId = sourceId,
        coverUrl = coverUrl,
    )
}
