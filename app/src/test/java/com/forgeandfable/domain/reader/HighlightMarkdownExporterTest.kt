package com.forgeandfable.domain.reader

import com.forgeandfable.data.local.entity.HighlightEntity
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HighlightMarkdownExporterTest {
    private val day = LocalDate.of(2026, 10, 26).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    private fun highlight(
        text: String,
        chapter: Int = 0,
        start: Int? = null,
        note: String = "",
        createdAt: Long = day,
    ) = HighlightEntity(
        libraryItemId = 1L,
        chapterIndex = chapter,
        selectedText = text,
        locator = start?.let { EpubTextLocator(chapter, it, it + text.length).encode() } ?: "chapter:$chapter;scroll:0.5",
        note = note,
        createdAt = createdAt,
    )

    private fun export(vararg highlights: HighlightEntity, author: String? = "Lewis Carroll") =
        HighlightMarkdownExporter.export(
            title = "Alice's Adventures in Wonderland",
            author = author,
            highlights = highlights.toList(),
            chapterLabel = { "Chapter ${it.chapterIndex + 1}" },
            exportedAt = day,
            zone = ZoneOffset.UTC,
        )

    @Test
    fun exportsTitleAuthorThenQuoteNoteAndDatePerHighlight() {
        val markdown = export(highlight("Curiouser and curiouser!", chapter = 1, start = 10, note = "Favourite line"))

        assertEquals(
            """
            # Alice's Adventures in Wonderland
            *by Lewis Carroll*

            1 highlight · exported 2026-10-26 from Forge & Fable

            ## Chapter 2

            > Curiouser and curiouser!

            **Note:** Favourite line

            *Highlighted 2026-10-26*

            """.trimIndent(),
            markdown,
        )
    }

    @Test
    fun groupsByChapterInReadingOrderAndOrdersWithinAChapterByPosition() {
        val markdown = export(
            highlight("later in two", chapter = 1, start = 500, createdAt = day),
            highlight("first in one", chapter = 0, start = 40, createdAt = day + 5),
            highlight("earlier in two", chapter = 1, start = 20, createdAt = day + 10),
        )

        val order = listOf("## Chapter 1", "> first in one", "## Chapter 2", "> earlier in two", "> later in two")
            .map { markdown.indexOf(it) }
        assertTrue("sections out of order: $order", order.zipWithNext().all { (a, b) -> a in 0 until b })
        assertEquals(1, Regex("## Chapter 2").findAll(markdown).count())
    }

    @Test
    fun escapesMarkdownInBookTextAndNotes() {
        val markdown = export(
            highlight("# Not a heading *or* _emphasis_ [link](x) <b>", start = 0, note = "- not a list | pipe"),
        )

        assertTrue(markdown.contains("> \\# Not a heading \\*or\\* \\_emphasis\\_ \\[link\\](x) \\<b\\>"))
        assertTrue(markdown.contains("**Note:** \\- not a list \\| pipe"))
    }

    @Test
    fun escapesOrderedListMarkersWithoutTouchingLaterPunctuation() {
        val markdown = export(highlight("1) First. Then more.", start = 0), highlight("2. Second", start = 30))

        assertTrue(markdown.contains("> 1\\) First. Then more."))
        assertTrue(markdown.contains("> 2\\. Second"))
    }

    @Test
    fun multiLineQuotesStayInsideOneBlockquote() {
        val markdown = export(highlight("First paragraph.\n\n\n  Second paragraph.", start = 0))

        assertTrue(markdown.contains("> First paragraph.\n>\n> Second paragraph.\n"))
    }

    @Test
    fun headingsStayOnOneLineWhenChapterTitlesContainLineBreaks() {
        val markdown = HighlightMarkdownExporter.export(
            title = "Alice's\nAdventures",
            author = null,
            highlights = listOf(highlight("Quote", start = 0)),
            chapterLabel = { "Chapter 4: CHAPTER II.\n  The Pool of Tears" },
            exportedAt = day,
            zone = ZoneOffset.UTC,
        )

        assertTrue(markdown.startsWith("# Alice's Adventures\n"))
        assertTrue(markdown.contains("\n## Chapter 4: CHAPTER II. The Pool of Tears\n"))
    }

    @Test
    fun omitsBlankAuthorAndNote() {
        val markdown = export(highlight("Quote", start = 0, note = "   "), author = " ")

        assertFalse(markdown.contains("*by"))
        assertFalse(markdown.contains("**Note:**"))
        assertTrue(markdown.contains("1 highlight ·"))
    }

    @Test
    fun fileNameDropsCharactersFilePickersReject() {
        assertEquals("Alice Wonderland - highlights.md", HighlightMarkdownExporter.fileName("Alice: / Wonderland"))
        assertEquals("Book - highlights.md", HighlightMarkdownExporter.fileName("  "))
    }

    @Test
    fun locatorRoundTripsAndRejectsLegacyOrInvalidValues() {
        val locator = EpubTextLocator(chapterIndex = 3, start = 120, end = 168)
        assertEquals("epub:v1;chapter=3;start=120;end=168", locator.encode())
        assertEquals(locator, EpubTextLocator.parse(locator.encode()))

        assertNull(EpubTextLocator.parse("chapter:3;scroll:0.4"))
        assertNull(EpubTextLocator.parse("page:12"))
        assertNull(EpubTextLocator.parse(""))
        assertNull(EpubTextLocator.parse(null))
        assertNull(EpubTextLocator.parse("epub:v1;chapter=3;start=50;end=50"))
        assertNull(EpubTextLocator.parse("epub:v1;chapter=3;start=-1;end=5"))
        assertNull(EpubTextLocator.parse("epub:v1;chapter=3;start=x;end=5"))
        assertNull(EpubTextLocator.parse("epub:v2;chapter=3;start=1;end=5"))
    }

    @Test
    fun unknownHighlightColourReadsAsYellow() {
        assertEquals(HighlightColor.YELLOW, HighlightColor.fromId("yellow"))
        assertEquals(HighlightColor.PINK, HighlightColor.fromId("PINK"))
        assertEquals(HighlightColor.YELLOW, HighlightColor.fromId("ultraviolet"))
        assertEquals(HighlightColor.YELLOW, HighlightColor.fromId(null))
    }
}
