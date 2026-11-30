package com.forgeandfable.domain.search

import org.junit.Assert.assertEquals
import org.junit.Test

class HtmlEntitiesTest {
    @Test
    fun decodeNumericAndNamedEntities() {
        assertEquals("'", HtmlEntities.decode("&#39;"))
        assertEquals("'", HtmlEntities.decode("&#x27;"))
        assertEquals("&", HtmlEntities.decode("&amp;"))
        assertEquals("\"", HtmlEntities.decode("&quot;"))
        assertEquals("'", HtmlEntities.decode("&apos;"))
        assertEquals("a&b \"c\"", HtmlEntities.decode("a&amp;b &quot;c&quot;"))
        assertEquals("Percy Jackson's Greek Gods", HtmlEntities.decode("Percy Jackson&#39;s Greek Gods"))
        assertEquals("plain", HtmlEntities.decode("plain"))
        assertEquals("keep &unknown; text", HtmlEntities.decode("keep &unknown; text"))
    }

    @Test
    fun decodedApostropheTitleLandsInTheTitleTier() {
        val title = HtmlEntities.decode("Percy Jackson&#39;s Greek Gods")
        val items = listOf(
            Hit("The Odyssey", "Homer"),
            Hit(title, "Archive"),
        )

        val ranked = SourceResultRanker.rank(
            items,
            "Percy Jackson's Greek Gods",
            "Rick Riordan",
            Hit::title,
            Hit::author,
        )

        assertEquals(title, ranked.first().title)
        assertEquals(
            1,
            SourceResultRanker.tier(
                "Percy Jackson's Greek Gods",
                "Rick Riordan",
                ranked.first().title,
                ranked.first().author,
            ),
        )
    }

    private data class Hit(val title: String, val author: String)
}
