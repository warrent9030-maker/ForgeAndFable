package com.forgeandfable.domain.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SourceResultRankerTest {
    private data class Hit(val title: String, val author: String)

    @Test
    fun rankPutsAuthorAndTitleMatchesAboveTitleOnlyForACommonTitle() {
        val items = listOf(
            Hit("Percy Jackson", "Someone Else"),
            Hit("The Odyssey", "Homer"),
            Hit("Percy Jackson", "Rick Riordan"),
            Hit("Percy Jackson and the Lightning Thief", "Rick Riordan"),
            Hit("Percy Jackson", "Another Author"),
        )

        val ranked = rank(items, "Percy Jackson", "Rick Riordan")

        assertEquals(
            listOf(
                Hit("Percy Jackson", "Rick Riordan"),
                Hit("Percy Jackson and the Lightning Thief", "Rick Riordan"),
                Hit("Percy Jackson", "Someone Else"),
                Hit("Percy Jackson", "Another Author"),
                Hit("The Odyssey", "Homer"),
            ),
            ranked,
        )
    }

    @Test
    fun rankMatchesReversedAuthorNamesAndSurnameOnly() {
        val items = listOf(
            Hit("This is what inequality looks like", "Pow, Jun Kai"),
            Hit("This is what inequality looks like", "Teo"),
            Hit("This is what inequality looks like", "Teo You Yenn"),
        )

        val ranked = rank(items, "This is what inequality looks like", "Youyenn Teo")

        assertEquals(
            listOf(
                Hit("This is what inequality looks like", "Teo"),
                Hit("This is what inequality looks like", "Teo You Yenn"),
                Hit("This is what inequality looks like", "Pow, Jun Kai"),
            ),
            ranked,
        )
    }

    @Test
    fun rankIsStableWithinATier() {
        val items = listOf(
            Hit("Percy Jackson", "Amy Author"),
            Hit("Dune", "Frank Herbert"),
            Hit("Percy Jackson", "Zoe Author"),
            Hit("Percy Jackson", "Rick Riordan"),
            Hit("Percy Jackson and the Olympians", "Rick Riordan"),
            Hit("Unrelated", "Nobody"),
        )

        val ranked = rank(items, "Percy Jackson", "Rick Riordan")

        assertEquals(
            listOf(
                Hit("Percy Jackson", "Rick Riordan"),
                Hit("Percy Jackson and the Olympians", "Rick Riordan"),
                Hit("Percy Jackson", "Amy Author"),
                Hit("Percy Jackson", "Zoe Author"),
                Hit("Dune", "Frank Herbert"),
                Hit("Unrelated", "Nobody"),
            ),
            ranked,
        )
    }

    @Test
    fun rankLiftsAnAuthorNamedInTheTitleToTheTopTier() {
        val items = listOf(
            Hit("This is what inequality looks like", "Someone Else"),
            Hit("Unrelated", "Youyenn Teo"),
            Hit("This is what inequality looks like, by Teo You Yenn", "Pow, Jun Kai"),
        )

        val ranked = rank(items, "This is what inequality looks like", "Youyenn Teo")

        assertEquals(
            listOf(
                Hit("This is what inequality looks like, by Teo You Yenn", "Pow, Jun Kai"),
                Hit("This is what inequality looks like", "Someone Else"),
                Hit("Unrelated", "Youyenn Teo"),
            ),
            ranked,
        )
        assertEquals(
            0,
            SourceResultRanker.tier(
                "This is what inequality looks like",
                "Youyenn Teo",
                "This is what inequality looks like, by Teo You Yenn",
                "Pow, Jun Kai",
            ),
        )
    }

    @Test
    fun rankLeavesOrderUnchangedWhenAuthorIsMissing() {
        val items = listOf(
            Hit("Other", "Anyone"),
            Hit("Percy Jackson", "Rick Riordan"),
            Hit("Percy Jackson", "Someone Else"),
        )

        assertSame(items, rank(items, "Percy Jackson", null))
        assertSame(items, rank(items, "Percy Jackson", "   "))
    }

    @Test
    fun shortTitleOnlyMatchesWholeWords() {
        assertEquals(false, SourceResultRanker.titlesMatch("It", "Little Women"))
        assertEquals(false, SourceResultRanker.titlesMatch("Us", "Ulysses"))
        assertEquals(true, SourceResultRanker.titlesMatch("It", "It (Unabridged)"))
    }

    @Test
    fun resultWithoutTheQuerySubtitleStillMatches() {
        assertEquals(true, SourceResultRanker.titlesMatch("Project Hail Mary: A Novel", "Project Hail Mary"))
        assertEquals(
            true,
            SourceResultRanker.titlesMatch("The Way of Kings (Stormlight Archive, Book 1)", "The Way of Kings"),
        )
        assertEquals(false, SourceResultRanker.titlesMatch("It Ends with Us", "It"))
        assertEquals(false, SourceResultRanker.titlesMatch("Dune Messiah", "Dune"))
    }

    @Test
    fun sharedFirstNameOrParticleIsNotAnAuthorMatch() {
        assertEquals(false, SourceResultRanker.authorsMatch("Rick Riordan", "Rick Smith"))
        assertEquals(false, SourceResultRanker.authorsMatch("Miguel de Cervantes", "Jean de La Fontaine"))
        assertEquals(false, SourceResultRanker.authorsMatch("Unknown", "Unknown"))
        assertEquals(true, SourceResultRanker.authorsMatch("Rick Riordan", "Riordan, Rick"))
        assertEquals(true, SourceResultRanker.authorsMatch("J.R.R. Tolkien", "Tolkien"))
        assertEquals(true, SourceResultRanker.authorsMatch("Miguel de Cervantes", "Cervantes Saavedra, Miguel de"))
    }

    @Test
    fun authorWordInsideTheMatchedTitleIsNotAnAuthorCredit() {
        assertEquals(
            1,
            SourceResultRanker.tier("The King of Kings", "Stephen King", "The King of Kings", "Anonymous"),
        )
    }

    @Test
    fun thenByOrdersWithinATierWithoutCrossingTiers() {
        val items = listOf(
            Hit("Unrelated", "Nobody"),
            Hit("Percy Jackson", "Someone Else"),
            Hit("Percy Jackson", "Rick Riordan"),
            Hit("Percy Jackson Box Set", "Rick Riordan"),
        )

        val ranked = SourceResultRanker.rank(
            items,
            "Percy Jackson",
            "Rick Riordan",
            Hit::title,
            Hit::author,
            thenBy = compareByDescending { it.title.length },
        )

        assertEquals(
            listOf(
                Hit("Percy Jackson Box Set", "Rick Riordan"),
                Hit("Percy Jackson", "Rick Riordan"),
                Hit("Percy Jackson", "Someone Else"),
                Hit("Unrelated", "Nobody"),
            ),
            ranked,
        )
    }

    private fun rank(items: List<Hit>, title: String, author: String?): List<Hit> =
        SourceResultRanker.rank(items, title, author, Hit::title, Hit::author)
}
