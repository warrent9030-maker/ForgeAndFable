package com.forgeandfable.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test

class MiniPlayerSubtitleTest {
    @Test
    fun timeLeftComesFirstSoTheEllipsisCutsTheChapter() {
        assertEquals(
            "1:35 left · CHAPTER VII. A Mad Tea-Party",
            MiniPlayerVisibility.subtitleLine("CHAPTER VII. A Mad Tea-Party", "1:35 left", null),
        )
    }

    @Test
    fun noSeparatorIsLeftWhenEitherPartIsMissing() {
        assertEquals("1:35 left in book", MiniPlayerVisibility.subtitleLine("", "1:35 left in book", null))
        assertEquals("1:35 left in book", MiniPlayerVisibility.subtitleLine("  ", " 1:35 left in book ", null))
        assertEquals("Chapter 3", MiniPlayerVisibility.subtitleLine("Chapter 3", null, null))
        assertEquals("", MiniPlayerVisibility.subtitleLine("", "", null))
    }

    @Test
    fun aStatusMessageReplacesTheWholeLine() {
        assertEquals("Reconnecting…", MiniPlayerVisibility.subtitleLine("Chapter 3", "1:35 left in book", "Reconnecting…"))
    }

    @Test
    fun identicalPartsAreShownOnce() {
        assertEquals("Lewis Carroll", MiniPlayerVisibility.subtitleLine("Lewis Carroll", "Lewis Carroll", null))
    }
}
