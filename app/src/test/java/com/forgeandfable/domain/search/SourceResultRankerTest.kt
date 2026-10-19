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

    private fun rank(items: List<Hit>, title: String, author: String?): List<Hit> =
        SourceResultRanker.rank(items, title, author, Hit::title, Hit::author)
}
