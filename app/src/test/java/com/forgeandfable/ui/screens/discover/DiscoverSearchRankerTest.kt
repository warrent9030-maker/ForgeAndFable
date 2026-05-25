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
    fun broadHarryPotterQueryRanksSevenRowlingNovelsAboveFranchiseCompanionItems() {
        val novels = listOf(
            item("Harry Potter and the Philosopher's Stone", "J. K. Rowling", sourceId = "book-1", coverUrl = "cover"),
            item("Harry Potter and the Chamber of Secrets", "J. K. Rowling", sourceId = "book-2", coverUrl = "cover"),
            item("Harry Potter and the Prisoner of Azkaban", "J. K. Rowling", sourceId = "book-3", coverUrl = "cover"),
            item("Harry Potter and the Goblet of Fire", "J. K. Rowling", sourceId = "book-4", coverUrl = "cover"),
            item("Harry Potter and the Order of the Phoenix", "J. K. Rowling", sourceId = "book-5", coverUrl = "cover"),
            item("Harry Potter and the Half-Blood Prince", "J. K. Rowling", sourceId = "book-6", coverUrl = "cover"),
            item("Harry Potter and the Deathly Hallows", "J. K. Rowling", sourceId = "book-7", coverUrl = "cover"),
        )
        val companionItems = listOf(
            item("Harry Potter", "J. K. Rowling", sourceId = "complete-collection", coverUrl = "cover")
                .copy(description = "Complete Collection Boxed Set"),
            item("Harry Potter", "Kevin Wilson, Matthew Reinhart", sourceId = "popup", coverUrl = "cover")
                .copy(description = "A Pop-Up Guide to Hogwarts"),
            item("Harry Potter: The Artifact Vault", "Jody Revenson", sourceId = "artifact", coverUrl = "cover"),
            item("Harry Potter: The Exhibition", "Betsy Holt", sourceId = "exhibition", coverUrl = "cover"),
            item("Harry Potter Coloring Book", "Scholastic", sourceId = "coloring", coverUrl = "cover"),
            item("Harry Potter: Cinematic Guide", "Felicity Baker", sourceId = "cinematic", coverUrl = "cover"),
        )

        val ranked = DiscoverSearchRanker.rank(
            query = "Harry potter",
            items = companionItems + novels,
        )

        val firstCompanionIndex = companionItems.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before companion results", ranked.indexOf(novel) < firstCompanionIndex)
        }
    }

    @Test
    fun broadMistbornQueryRanksSandersonNovelsAboveOpenLibrarySecondaryAndMetaItems() {
        val novels = listOf(
            item("The Final Empire", "Brandon Sanderson", sourceId = "final-empire", coverUrl = "cover"),
            item("The Well of Ascension", "Brandon Sanderson", sourceId = "well", coverUrl = "cover"),
            item("The Hero of Ages: Book Three of Mistborn", "Brandon Sanderson", sourceId = "hero", coverUrl = "cover"),
            item("The Alloy of Law: A Mistborn Novel", "Brandon Sanderson", sourceId = "alloy", coverUrl = "cover"),
            item("Shadows of Self: A Mistborn Novel", "Brandon Sanderson", sourceId = "shadows", coverUrl = "cover"),
            item("The Bands of Mourning: A Mistborn Novel", "Brandon Sanderson", sourceId = "bands", coverUrl = "cover"),
            item("The Lost Metal: A Mistborn Novel", "Brandon Sanderson", sourceId = "lost-metal", coverUrl = "cover"),
        )
        val secondary = listOf(
            item("Mistborn", "Brandon Sanderson", sourceId = "mistborn-collection", coverUrl = "cover")
                .copy(description = "The Mistborn Trilogy boxed collection"),
            item("Mistborn", "Unknown Author", sourceId = "mistborn-placeholder", coverUrl = null),
            item("Mistborn: A BookCaps Study Guide", "BookCaps", sourceId = "bookcaps", coverUrl = "cover"),
            item("Mistborn 7 Books Collection", "Brandon Sanderson", sourceId = "seven-books", coverUrl = "cover"),
            item("Mistborn Saga 7 Book Series", "Collection Press", sourceId = "saga-series", coverUrl = "cover"),
            item("Mistborn Segunda Era Collection", "Brandon Sanderson", sourceId = "segunda-era", coverUrl = "cover"),
            item("Mistborn Trilogy Boxed Set", "Brandon Sanderson", sourceId = "boxed", coverUrl = "cover"),
            item("Mistborn Complete Series Collection", "Brandon Sanderson", sourceId = "complete", coverUrl = "cover"),
            item("Brandon Sanderson's Fantasy Worlds", "Fantasy Guide Press", sourceId = "meta", coverUrl = "cover"),
        )

        val ranked = DiscoverSearchRanker.rank(
            query = "mistborn",
            items = secondary + novels,
        )

        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before secondary results", ranked.indexOf(novel) < firstSecondaryIndex)
        }
    }

    @Test
    fun requestedMistbornSecondaryIntentCanRankBoxedSetAndCompanionItems() {
        val boxedSet = item("Mistborn Trilogy Boxed Set", "Brandon Sanderson", sourceId = "boxed", coverUrl = "cover")
        val boxSet = item("Mistborn Trilogy Box Set", "Brandon Sanderson", sourceId = "box", coverUrl = "cover")
        val trilogy = item("Mistborn Trilogy", "Brandon Sanderson", sourceId = "trilogy", coverUrl = "cover")
        val completeSeries = item("Mistborn Complete Series Collection", "Brandon Sanderson", sourceId = "complete", coverUrl = "cover")
        val collection = item("Mistborn 7 Books Collection", "Brandon Sanderson", sourceId = "collection", coverUrl = "cover")
        val bookSeries = item("Mistborn Saga 7 Book Series", "Brandon Sanderson", sourceId = "book-series", coverUrl = "cover")
        val companion = item("Mistborn Companion", "Guide Press", sourceId = "companion", coverUrl = "cover")
        val novel = item("The Final Empire", "Brandon Sanderson", sourceId = "novel", coverUrl = "cover")

        val boxedResult = DiscoverSearchRanker.rank(
            query = "mistborn boxed set",
            items = listOf(novel, boxedSet),
        )
        val boxResult = DiscoverSearchRanker.rank(
            query = "mistborn box set",
            items = listOf(novel, boxSet),
        )
        val companionResult = DiscoverSearchRanker.rank(
            query = "mistborn companion",
            items = listOf(novel, companion),
        )
        val trilogyResult = DiscoverSearchRanker.rank(
            query = "mistborn trilogy",
            items = listOf(novel, trilogy),
        )
        val completeSeriesResult = DiscoverSearchRanker.rank(
            query = "mistborn complete series",
            items = listOf(novel, completeSeries),
        )
        val collectionResult = DiscoverSearchRanker.rank(
            query = "mistborn collection",
            items = listOf(novel, collection),
        )
        val bookSeriesResult = DiscoverSearchRanker.rank(
            query = "mistborn book series",
            items = listOf(novel, bookSeries),
        )

        assertEquals(boxedSet, boxedResult.first())
        assertEquals(boxSet, boxResult.first())
        assertEquals(companion, companionResult.first())
        assertEquals(trilogy, trilogyResult.first())
        assertEquals(completeSeries, completeSeriesResult.first())
        assertEquals(collection, collectionResult.first())
        assertEquals(bookSeries, bookSeriesResult.first())
    }

    @Test
    fun broadDuneQueryRanksNovelsAboveReferenceMediaAndMerchItems() {
        val novels = listOf(
            item("Dune", "Frank Herbert", sourceId = "dune", coverUrl = "cover"),
            item("Dune Messiah", "Frank Herbert", sourceId = "messiah", coverUrl = "cover"),
            item("Children of Dune", "Frank Herbert", sourceId = "children", coverUrl = "cover"),
        )
        val secondary = listOf(
            item("The Dune Encyclopedia", "Willis E. McNelly", sourceId = "encyclopedia", coverUrl = "cover"),
            item("Dune: The Official Movie Graphic Novel", "Brian Herbert", sourceId = "movie", coverUrl = "cover"),
            item("Dune Soundtrack: Piano Solo", "Hans Zimmer", sourceId = "music", coverUrl = "cover"),
            item("Dune Poster Collection", "Poster Press", sourceId = "poster", coverUrl = "cover"),
        )

        val ranked = DiscoverSearchRanker.rank(
            query = "dune",
            items = secondary + novels,
        )

        assertEquals(novels.first(), ranked.first())
        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before secondary results", ranked.indexOf(novel) < firstSecondaryIndex)
        }
    }

    @Test
    fun broadPercyJacksonQueryRanksPrimaryNovelsAboveGenericCollections() {
        val novels = listOf(
            item("Percy Jackson and the Lightning Thief", "Rick Riordan", sourceId = "lightning", coverUrl = "cover"),
            item("Percy Jackson and the Sea of Monsters", "Rick Riordan", sourceId = "sea", coverUrl = "cover"),
            item("Percy Jackson and the Titan's Curse", "Rick Riordan", sourceId = "titan", coverUrl = "cover"),
        )
        val secondary = listOf(
            item("Percy Jackson 5 Books Collection", "Rick Riordan", sourceId = "collection", coverUrl = "cover"),
            item("Percy Jackson Complete Series Box Set", "Rick Riordan", sourceId = "box", coverUrl = "cover"),
            item("Percy Jackson Unofficial Trivia Quiz", "Trivia Press", sourceId = "trivia", coverUrl = "cover"),
        )

        val ranked = DiscoverSearchRanker.rank(
            query = "percy jackson",
            items = secondary + novels,
        )

        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before generic collections", ranked.indexOf(novel) < firstSecondaryIndex)
        }
    }

    @Test
    fun queryUsingSeriesRanksPrimaryNovelsAboveGenericCollections() {
        val novels = listOf(
            item("Emberfall: The First Crown", "Alex Vale", sourceId = "first", coverUrl = "cover"),
            item("Ashbound: An Emberfall Novel", "Alex Vale", sourceId = "ashbound", coverUrl = "cover"),
        )
        val secondary = listOf(
            item("Emberfall Series", "Collection Press", sourceId = "series", coverUrl = "cover"),
            item("Emberfall 3 Books Collection", "Alex Vale", sourceId = "collection", coverUrl = "cover"),
            item("Emberfall Complete Series Box Set", "Alex Vale", sourceId = "box", coverUrl = "cover"),
            item("Emberfall Saga 3 Book Series", "Collection Press", sourceId = "saga-series", coverUrl = "cover"),
        )

        val ranked = DiscoverSearchRanker.rank(
            query = "emberfall series",
            items = secondary + novels,
        )

        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue(
                "${novel.title} should rank before generic collection results",
                ranked.indexOf(novel) < firstSecondaryIndex,
            )
        }
    }

    @Test
    fun queryUsingSagaRanksPrimaryNovelsAboveGenericCollections() {
        val novels = listOf(
            item("Moonforge: Book One of Starfall", "Lena Ward", sourceId = "moonforge", coverUrl = "cover"),
            item("Sunspire: A Starfall Novel", "Lena Ward", sourceId = "sunspire", coverUrl = "cover"),
        )
        val secondary = listOf(
            item("Starfall Saga", "Collection Press", sourceId = "saga", coverUrl = "cover"),
            item("Starfall Saga 2 Book Series", "Collection Press", sourceId = "saga-series", coverUrl = "cover"),
            item("Starfall Complete Series Collection", "Lena Ward", sourceId = "complete", coverUrl = "cover"),
        )

        val ranked = DiscoverSearchRanker.rank(
            query = "starfall saga",
            items = secondary + novels,
        )

        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue(
                "${novel.title} should rank before generic collection results",
                ranked.indexOf(novel) < firstSecondaryIndex,
            )
        }
    }

    @Test
    fun requestedSecondaryIntentCanRankSecondaryDiscoverItems() {
        val encyclopedia = item("The Dune Encyclopedia", "Willis E. McNelly", sourceId = "encyclopedia", coverUrl = "cover")
        val novel = item("Dune", "Frank Herbert", sourceId = "dune", coverUrl = "cover")
        val coloring = item("Harry Potter Coloring Book", "Scholastic", sourceId = "coloring", coverUrl = "cover")
        val potterNovel = item("Harry Potter and the Chamber of Secrets", "J. K. Rowling", sourceId = "hp2", coverUrl = "cover")

        val duneResult = DiscoverSearchRanker.rank(
            query = "Dune encyclopedia",
            items = listOf(novel, encyclopedia),
        )
        val coloringResult = DiscoverSearchRanker.rank(
            query = "Harry Potter coloring book",
            items = listOf(potterNovel, coloring),
        )

        assertEquals(encyclopedia, duneResult.first())
        assertEquals(coloring, coloringResult.first())
    }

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
