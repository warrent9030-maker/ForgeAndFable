package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.model.OpenLibrarySearchResult
import com.forgeandfable.data.remote.model.OpenLibrarySubjectAuthor
import com.forgeandfable.data.remote.model.OpenLibrarySubjectWork
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenLibraryRepositoryTest {

    @Test
    fun searchResultsMapToEbookLibraryItems() {
        val results = listOf(
            OpenLibrarySearchResult(
                title = "Trending Novel",
                author = "A. Author",
                coverUrl = "https://covers.openlibrary.org/b/id/1-L.jpg",
                workKey = "/works/OL1W",
                editionKey = "OL1M",
                editionCount = 10,
                ebookCount = 2,
                languages = listOf("eng"),
                subjects = listOf("fiction"),
            ),
        )

        val items = mapOpenLibrarySearchResultsToLibraryItems(results)

        assertEquals(1, items.size)
        assertEquals("Trending Novel", items[0].title)
        assertEquals("A. Author", items[0].author)
        assertEquals(MediaType.EBOOK, items[0].mediaType)
        assertEquals(ContentSource.OPEN_LIBRARY, items[0].source)
        assertEquals("OL1M", items[0].sourceId)
        assertEquals("https://covers.openlibrary.org/b/id/1-L.jpg", items[0].coverUrl)
        assertEquals("fiction", items[0].genres)
    }

    @Test
    fun subjectWorksMapToGenreAwareLibraryItemsSortedByQuality() {
        val richWork = OpenLibrarySubjectWork(
            key = "/works/OL-rich",
            title = "A Rich Fantasy",
            authors = listOf(OpenLibrarySubjectAuthor("A. Author")),
            coverId = 123,
            editionCount = 40,
            ebookCount = 8,
            subject = listOf("fantasy", "magic", "Fantasy"),
            hasFullText = true,
            publicScan = true,
            internetArchiveIds = "richfantasy",
        )
        val sparseWork = OpenLibrarySubjectWork(
            key = "/works/OL-sparse",
            title = "Sparse Fantasy",
            authors = emptyList(),
            editionCount = 1,
            subject = emptyList(),
        )

        val items = mapOpenLibrarySubjectWorks(
            subject = "fantasy",
            works = listOf(sparseWork, richWork),
        )

        assertEquals(listOf("A Rich Fantasy", "Sparse Fantasy"), items.map { it.title })
        val first = items.first()
        assertEquals("A. Author", first.author)
        assertEquals("fantasy, magic", first.genres)
        assertEquals("https://covers.openlibrary.org/b/id/123-L.jpg", first.coverUrl)
        assertEquals(ContentSource.OPEN_LIBRARY, first.source)
        assertEquals(MediaType.EBOOK, first.mediaType)
        assertEquals("OL-rich", first.sourceId)
        assertEquals("https://openlibrary.org/works/OL-rich", first.remoteUrl)
    }

    @Test
    fun broadHarryPotterQueryRanksSevenRowlingNovelsAboveFranchiseCompanionItems() {
        val novels = listOf(
            result("Harry Potter and the Philosopher's Stone", "J. K. Rowling", "Bloomsbury", "cover", 520, 60),
            result("Harry Potter and the Chamber of Secrets", "J. K. Rowling", "Bloomsbury", "cover", 470, 55),
            result("Harry Potter and the Prisoner of Azkaban", "J. K. Rowling", "Bloomsbury", "cover", 450, 52),
            result("Harry Potter and the Goblet of Fire", "J. K. Rowling", "Bloomsbury", "cover", 430, 50),
            result("Harry Potter and the Order of the Phoenix", "J. K. Rowling", "Bloomsbury", "cover", 410, 48),
            result("Harry Potter and the Half-Blood Prince", "J. K. Rowling", "Bloomsbury", "cover", 390, 46),
            result("Harry Potter and the Deathly Hallows", "J. K. Rowling", "Bloomsbury", "cover", 380, 44),
        )
        val companionItems = listOf(
            result("Harry Potter", "J. K. Rowling", "Scholastic", "cover", 600, 80),
            result("Harry Potter", "Kevin Wilson, Matthew Reinhart", "Insight Editions", "cover", 120, 15)
                .copy(description = "A Pop-Up Guide to Hogwarts"),
            result("Harry Potter: The Artifact Vault", "Jody Revenson", "Harper Design", "cover", 95, 12),
            result("Harry Potter: The Exhibition", "Betsy Holt", "Scholastic", "cover", 80, 10),
            result("Harry Potter Coloring Book", "Scholastic", "Scholastic", "cover", 150, 20),
            result("Harry Potter Complete Collection Boxed Set", "J. K. Rowling", "Scholastic", "cover", 700, 90),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "Harry potter",
            results = companionItems + novels,
        )

        val firstCompanionIndex = companionItems.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before companion results", ranked.indexOf(novel) < firstCompanionIndex)
        }
    }

    @Test
    fun broadMistbornQueryRanksSandersonNovelsAboveOpenLibrarySecondaryAndMetaItems() {
        val novels = listOf(
            result("The Final Empire", "Brandon Sanderson", "Tor", "cover", 180, 35),
            result("The Well of Ascension", "Brandon Sanderson", "Tor", "cover", 140, 28),
            result("The Hero of Ages: Book Three of Mistborn", "Brandon Sanderson", "Tor", "cover", 130, 26),
            result("The Alloy of Law: A Mistborn Novel", "Brandon Sanderson", "Tor", "cover", 120, 24),
            result("Shadows of Self: A Mistborn Novel", "Brandon Sanderson", "Tor", "cover", 110, 22),
            result("The Bands of Mourning: A Mistborn Novel", "Brandon Sanderson", "Tor", "cover", 100, 20),
            result("The Lost Metal: A Mistborn Novel", "Brandon Sanderson", "Tor", "cover", 90, 18),
        )
        val secondary = listOf(
            result("Mistborn", "Brandon Sanderson", "Tor", "cover", 220, 40)
                .copy(description = "The Mistborn Trilogy boxed collection"),
            result("Mistborn", null, "Open Library", null, 1, 0),
            result("Mistborn: A BookCaps Study Guide", "BookCaps", "BookCaps", "cover", 60, 8),
            result("Mistborn 7 Books Collection", "Brandon Sanderson", "Tor", "cover", 300, 50),
            result("Mistborn Saga 7 Book Series", "Collection Press", "Collection Press", "cover", 260, 45),
            result("Mistborn Segunda Era Collection", "Brandon Sanderson", "Tor", "cover", 240, 40),
            result("Mistborn Trilogy Boxed Set", "Brandon Sanderson", "Tor", "cover", 320, 55),
            result("Mistborn Complete Series Collection", "Brandon Sanderson", "Tor", "cover", 340, 60),
            result("Brandon Sanderson's Fantasy Worlds", "Fantasy Guide Press", "Guide Press", "cover", 380, 65),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "mistborn",
            results = secondary + novels,
        )

        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before secondary results", ranked.indexOf(novel) < firstSecondaryIndex)
        }
    }

    @Test
    fun broadMistbornQueryClustersDuplicateOpenLibraryEditionsByWork() {
        val finalEmpireEnglish = result(
            title = "Mistborn: The Final Empire",
            author = "Brandon Sanderson",
            publisher = "Tor",
            coverUrl = "cover",
            editionCount = 180,
            ebookCount = 35,
            workKey = "/works/OL-final-empire",
            editionKey = "OL1M",
            languages = listOf("eng"),
            hasFullText = true,
            publicScan = true,
            internetArchiveIds = listOf("mistbornfinalempire"),
        )
        val finalEmpirePlaceholder = result(
            title = "Mistborn: The Final Empire",
            author = "Brandon Sanderson",
            publisher = "Open Library",
            coverUrl = null,
            editionCount = 180,
            ebookCount = 35,
            workKey = "/works/OL-final-empire",
            editionKey = "OL2M",
        )
        val finalEmpireTranslation = result(
            title = "Mistborn: El imperio final",
            author = "Brandon Sanderson",
            publisher = "Nova",
            coverUrl = "cover",
            editionCount = 180,
            ebookCount = 35,
            workKey = "/works/OL-final-empire",
            editionKey = "OL3M",
            languages = listOf("spa"),
        )
        val nextNovel = result(
            title = "The Well of Ascension: Book Two of Mistborn",
            author = "Brandon Sanderson",
            publisher = "Tor",
            coverUrl = "cover",
            editionCount = 140,
            ebookCount = 28,
            workKey = "/works/OL-well",
            editionKey = "OL4M",
            languages = listOf("eng"),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "mistborn",
            results = listOf(finalEmpirePlaceholder, finalEmpireTranslation, nextNovel, finalEmpireEnglish),
        )

        assertEquals(2, ranked.size)
        assertEquals(finalEmpireEnglish, ranked.first())
        assertTrue(finalEmpirePlaceholder !in ranked)
        assertTrue(finalEmpireTranslation !in ranked)
    }

    @Test
    fun explicitSecondaryIntentKeepsDescriptionOnlySecondaryCandidateInSharedWorkCluster() {
        val novel = result(
            title = "Emberfall",
            author = "Alex Vale",
            publisher = "Northstar",
            coverUrl = "cover",
            editionCount = 60,
            ebookCount = 12,
            workKey = "/works/OL-emberfall",
            editionKey = "OL1M",
            languages = listOf("eng"),
        )
        val studyGuide = result(
            title = "Emberfall",
            author = "Reader Notes",
            publisher = "Reader Notes",
            coverUrl = "cover",
            editionCount = 8,
            ebookCount = 2,
            workKey = "/works/OL-emberfall",
            editionKey = "OL2M",
            languages = listOf("eng"),
            description = "Unofficial study guide and chapter summary for Emberfall",
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "emberfall study guide",
            results = listOf(novel, studyGuide),
        )

        assertEquals(2, ranked.size)
        assertEquals(studyGuide, ranked.first())
        assertTrue(novel in ranked)
    }

    @Test
    fun explicitSecondaryIntentKeepsPublisherOnlySecondaryCandidateInTitleAuthorCluster() {
        val novel = result(
            title = "Riverlight",
            author = "Sam Archer",
            publisher = "Northstar",
            coverUrl = "cover",
            editionCount = 80,
            ebookCount = 20,
            editionKey = "OL1M",
            languages = listOf("eng"),
        )
        val companion = result(
            title = "Riverlight",
            author = "Sam Archer",
            publisher = "Reference Companion Press",
            coverUrl = "cover",
            editionCount = 7,
            ebookCount = 1,
            editionKey = "OL2M",
            languages = listOf("eng"),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "riverlight companion",
            results = listOf(novel, companion),
        )

        assertEquals(2, ranked.size)
        assertEquals(companion, ranked.first())
        assertTrue(novel in ranked)
    }

    @Test
    fun genericSeriesQueryRanksPrimaryNovelsAboveCollectionsAndStudyGuides() {
        val novels = listOf(
            result(
                title = "Emberfall: The First Crown",
                author = "Alex Vale",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 45,
                ebookCount = 9,
                workKey = "/works/OL-emberfall-1",
                languages = listOf("eng"),
            ),
            result(
                title = "Ashbound: An Emberfall Novel",
                author = "Alex Vale",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 38,
                ebookCount = 8,
                workKey = "/works/OL-emberfall-2",
                languages = listOf("eng"),
            ),
            result(
                title = "The Glass War: Book Three of Emberfall",
                author = "Alex Vale",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 34,
                ebookCount = 7,
                workKey = "/works/OL-emberfall-3",
                languages = listOf("eng"),
            ),
        )
        val secondary = listOf(
            result("Emberfall 3 Books Collection", "Alex Vale", "Northstar", "cover", 70, 15),
            result("Emberfall Complete Series Box Set", "Alex Vale", "Northstar", "cover", 72, 16),
            result("Emberfall Unofficial Study Guide", "Reader Notes", "Reader Notes", "cover", 30, 4),
            result("Emberfall Companion", "Reference House", "Reference House", "cover", 25, 3),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "emberfall",
            results = secondary + novels,
        )

        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue(
                "${novel.title} should rank before generic secondary results",
                ranked.indexOf(novel) < firstSecondaryIndex,
            )
        }
    }

    @Test
    fun queryUsingSeriesStillRanksPrimaryNovelsAboveCollections() {
        val novels = listOf(
            result(
                title = "Emberfall: The First Crown",
                author = "Alex Vale",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 45,
                ebookCount = 9,
                workKey = "/works/OL-emberfall-1",
                languages = listOf("eng"),
            ),
            result(
                title = "Ashbound: An Emberfall Novel",
                author = "Alex Vale",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 38,
                ebookCount = 8,
                workKey = "/works/OL-emberfall-2",
                languages = listOf("eng"),
            ),
        )
        val secondary = listOf(
            result("Emberfall Series", "Collection Press", "Collection Press", "cover", 90, 20),
            result("Emberfall 3 Books Collection", "Alex Vale", "Northstar", "cover", 70, 15),
            result("Emberfall Complete Series Box Set", "Alex Vale", "Northstar", "cover", 72, 16),
            result("Emberfall Saga 3 Book Series", "Collection Press", "Collection Press", "cover", 75, 18),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "emberfall series",
            results = secondary + novels,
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
    fun queryUsingSagaStillRanksPrimaryNovelsAboveCollections() {
        val novels = listOf(
            result(
                title = "Moonforge: Book One of Starfall",
                author = "Lena Ward",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 45,
                ebookCount = 9,
                workKey = "/works/OL-starfall-1",
                languages = listOf("eng"),
            ),
            result(
                title = "Sunspire: A Starfall Novel",
                author = "Lena Ward",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 38,
                ebookCount = 8,
                workKey = "/works/OL-starfall-2",
                languages = listOf("eng"),
            ),
        )
        val secondary = listOf(
            result("Starfall Saga", "Collection Press", "Collection Press", "cover", 90, 20),
            result("Starfall Saga 2 Book Series", "Collection Press", "Collection Press", "cover", 75, 18),
            result("Starfall Complete Series Collection", "Lena Ward", "Northstar", "cover", 72, 16),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "starfall saga",
            results = secondary + novels,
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
    fun requestedMistbornSecondaryIntentCanRankOpenLibraryBoxedSetAndCompanionItems() {
        val boxedSet = result("Mistborn Trilogy Boxed Set", "Brandon Sanderson", "Tor", "cover", 320, 55)
        val boxSet = result("Mistborn Trilogy Box Set", "Brandon Sanderson", "Tor", "cover", 320, 55)
        val trilogy = result("Mistborn Trilogy", "Brandon Sanderson", "Tor", "cover", 320, 55)
        val completeSeries = result("Mistborn Complete Series Collection", "Brandon Sanderson", "Tor", "cover", 340, 60)
        val collection = result("Mistborn 7 Books Collection", "Brandon Sanderson", "Tor", "cover", 330, 58)
        val bookSeries = result("Mistborn Saga 7 Book Series", "Brandon Sanderson", "Tor", "cover", 330, 58)
        val companion = result("Mistborn Companion", "Guide Press", "Guide Press", "cover", 60, 8)
        val novel = result("The Final Empire", "Brandon Sanderson", "Tor", "cover", 180, 35)

        val boxedRanked = rankOpenLibraryResultsForSearch(
            query = "mistborn boxed set",
            results = listOf(novel, boxedSet),
        )
        val boxRanked = rankOpenLibraryResultsForSearch(
            query = "mistborn box set",
            results = listOf(novel, boxSet),
        )
        val companionRanked = rankOpenLibraryResultsForSearch(
            query = "mistborn companion",
            results = listOf(novel, companion),
        )
        val trilogyRanked = rankOpenLibraryResultsForSearch(
            query = "mistborn trilogy",
            results = listOf(novel, trilogy),
        )
        val completeSeriesRanked = rankOpenLibraryResultsForSearch(
            query = "mistborn complete series",
            results = listOf(novel, completeSeries),
        )
        val collectionRanked = rankOpenLibraryResultsForSearch(
            query = "mistborn collection",
            results = listOf(novel, collection),
        )
        val bookSeriesRanked = rankOpenLibraryResultsForSearch(
            query = "mistborn book series",
            results = listOf(novel, bookSeries),
        )

        assertEquals(boxedSet, boxedRanked.first())
        assertEquals(boxSet, boxRanked.first())
        assertEquals(companion, companionRanked.first())
        assertEquals(trilogy, trilogyRanked.first())
        assertEquals(completeSeries, completeSeriesRanked.first())
        assertEquals(collection, collectionRanked.first())
        assertEquals(bookSeries, bookSeriesRanked.first())
    }

    @Test
    fun broadDuneQueryRanksNovelsAboveReferenceMediaAndMerchItems() {
        val novels = listOf(
            result("Dune", "Frank Herbert", "Ace", "cover", 620, 80),
            result("Dune Messiah", "Frank Herbert", "Ace", "cover", 300, 50),
            result("Children of Dune", "Frank Herbert", "Ace", "cover", 290, 45),
        )
        val secondary = listOf(
            result("The Dune Encyclopedia", "Willis E. McNelly", "Berkley", "cover", 200, 30),
            result("Dune: The Official Movie Graphic Novel", "Brian Herbert", "Abrams", "cover", 190, 28),
            result("Dune Soundtrack: Piano Solo", "Hans Zimmer", "Hal Leonard", "cover", 180, 25),
            result("Dune Poster Collection", "Poster Press", "Poster Press", "cover", 170, 22),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "dune",
            results = secondary + novels,
        )

        assertEquals(novels.first(), ranked.first())
        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before secondary results", ranked.indexOf(novel) < firstSecondaryIndex)
        }
    }

    @Test
    fun broadWheelOfTimeQueryRanksPrimaryNovelsAboveGenericCollections() {
        val novels = listOf(
            result("The Eye of the World: Book One of The Wheel of Time", "Robert Jordan", "Tor", "cover", 260, 45),
            result("The Great Hunt: Book Two of The Wheel of Time", "Robert Jordan", "Tor", "cover", 230, 40),
            result("The Dragon Reborn: Book Three of The Wheel of Time", "Robert Jordan", "Tor", "cover", 220, 38),
        )
        val secondary = listOf(
            result("Wheel of Time 14 Books Collection", "Robert Jordan", "Tor", "cover", 420, 80),
            result("Wheel of Time Complete Series Box Set", "Robert Jordan", "Tor", "cover", 400, 75),
            result("Wheel of Time Unofficial Companion", "Guide Press", "Guide Press", "cover", 180, 20),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "wheel of time",
            results = secondary + novels,
        )

        val firstSecondaryIndex = secondary.minOf { ranked.indexOf(it) }
        novels.forEach { novel ->
            assertTrue("${novel.title} should rank before generic collections", ranked.indexOf(novel) < firstSecondaryIndex)
        }
    }

    @Test
    fun requestedSecondaryIntentCanRankOpenLibrarySecondaryItems() {
        val encyclopedia = result("The Dune Encyclopedia", "Willis E. McNelly", "Berkley", "cover", 200, 30)
        val novel = result("Dune", "Frank Herbert", "Ace", "cover", 620, 80)
        val coloring = result("Harry Potter Coloring Book", "Scholastic", "Scholastic", "cover", 150, 20)
        val potterNovel = result("Harry Potter and the Chamber of Secrets", "J. K. Rowling", "Bloomsbury", "cover", 470, 55)

        val duneRanked = rankOpenLibraryResultsForSearch(
            query = "Dune encyclopedia",
            results = listOf(novel, encyclopedia),
        )
        val coloringRanked = rankOpenLibraryResultsForSearch(
            query = "Harry Potter coloring book",
            results = listOf(potterNovel, coloring),
        )

        assertEquals(encyclopedia, duneRanked.first())
        assertEquals(coloring, coloringRanked.first())
    }

    @Test
    fun broadQueryDoesNotPenalizeNormalNovelForBroadMediaOrEducationSubjects() {
        val novel = result(
            title = "Riverlight",
            author = "Sam Archer",
            publisher = "Northstar",
            coverUrl = "cover",
            editionCount = 80,
            ebookCount = 20,
            languages = listOf("eng"),
            subjects = listOf("fiction", "media tie-in", "education"),
        )
        val boxedSet = result(
            title = "Riverlight Boxed Set",
            author = "Sam Archer",
            publisher = "Northstar",
            coverUrl = "cover",
            editionCount = 90,
            ebookCount = 25,
            languages = listOf("eng"),
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "riverlight",
            results = listOf(boxedSet, novel),
        )

        assertEquals(novel, ranked.first())
    }

    @Test
    fun openLibrarySourceIdPrefersEditionThenWorkThenTitle() {
        assertEquals(
            "OL-edition",
            result(
                title = "Riverlight",
                author = "Sam Archer",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 1,
                ebookCount = 1,
                editionKey = "OL-edition",
                workKey = "/works/OL-work",
            ).openLibrarySourceId(),
        )
        assertEquals(
            "OL-work",
            result(
                title = "Riverlight",
                author = "Sam Archer",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 1,
                ebookCount = 1,
                workKey = "/works/OL-work",
            ).openLibrarySourceId(),
        )
        assertEquals(
            "Riverlight",
            result(
                title = "Riverlight",
                author = "Sam Archer",
                publisher = "Northstar",
                coverUrl = "cover",
                editionCount = 1,
                ebookCount = 1,
            ).openLibrarySourceId(),
        )
    }

    @Test
    fun harryPotterSorcererQueryRanksPhilosopherStoneRowlingWorkAboveSoundtrackAndKit() {
        val soundtrack = result(
            title = "Harry Potter and Sorcerer Stone Soundtrack",
            author = "Various Artists",
            publisher = "Music Publications",
            coverUrl = "https://example.com/soundtrack.jpg",
            editionCount = 2,
            ebookCount = 1,
        )
        val kit = result(
            title = "Harry Potter Sorcerer Stone Kit",
            author = "Delta Education",
            publisher = "Delta Education",
            coverUrl = "https://example.com/kit.jpg",
            editionCount = 4,
            ebookCount = 1,
        )
        val canonical = result(
            title = "Harry Potter and the Philosopher Stone",
            author = "J. K. Rowling",
            publisher = "Bloomsbury",
            coverUrl = "https://example.com/canonical.jpg",
            editionCount = 400,
            ebookCount = 40,
        )

        val ranked = rankOpenLibraryResultsForSearch(
            query = "Harry potter sorcerer",
            results = listOf(soundtrack, kit, canonical),
        )

        assertEquals(canonical, ranked.first())
        assertTrue(ranked.indexOf(canonical) < ranked.indexOf(soundtrack))
        assertTrue(ranked.indexOf(canonical) < ranked.indexOf(kit))
    }

    private fun result(
        title: String,
        author: String?,
        publisher: String,
        coverUrl: String?,
        editionCount: Int,
        ebookCount: Int,
        editionKey: String? = null,
        workKey: String? = null,
        languages: List<String> = emptyList(),
        hasFullText: Boolean = false,
        publicScan: Boolean = false,
        internetArchiveIds: List<String> = emptyList(),
        subjects: List<String> = emptyList(),
        description: String? = null,
    ) = OpenLibrarySearchResult(
        title = title,
        author = author,
        publisher = publisher,
        coverUrl = coverUrl,
        editionCount = editionCount,
        ebookCount = ebookCount,
        editionKey = editionKey,
        workKey = workKey,
        languages = languages,
        hasFullText = hasFullText,
        publicScan = publicScan,
        internetArchiveIds = internetArchiveIds,
        subjects = subjects,
        description = description,
    )
}
