package com.forgeandfable.domain.reader

import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookSearchTest {
    private fun book(vararg chapters: String) = chapters.mapIndexed { index, html ->
        SearchableChapter(index, "<html><head><title>Head Rabbit</title></head><body>$html</body></html>")
    }

    @Test
    fun matchesIgnoringCaseAcrossChaptersInReadingOrder() {
        val result = BookSearch.search(
            book("<p>The White Rabbit ran.</p>", "<p>No match here.</p>", "<p>rabbit and RABBIT</p>"),
            "rabbit",
        )

        assertEquals(listOf(0, 2, 2), result.hits.map { it.chapterIndex })
        assertEquals(listOf(0, 0, 1), result.hits.map { it.ordinal })
        assertFalse(result.truncated)
    }

    @Test
    fun matchesIgnoringAccentsInEitherDirection() {
        val chapters = book("<p>Le café était fermé.</p>", "<p>A naive cafe.</p>")

        assertEquals(listOf(0, 1), BookSearch.search(chapters, "cafe").hits.map { it.chapterIndex })
        assertEquals(listOf(0, 1), BookSearch.search(chapters, "CAFÉ").hits.map { it.chapterIndex })
        assertEquals(1, BookSearch.search(chapters, "etait ferme").hits.size)
    }

    @Test
    fun noMatchesAndTooShortQueriesReturnNothing() {
        val chapters = book("<p>Alice</p>")

        assertTrue(BookSearch.search(chapters, "dormouse").hits.isEmpty())
        assertTrue(BookSearch.search(chapters, "a").hits.isEmpty())
        assertTrue(BookSearch.search(chapters, "  ").hits.isEmpty())
    }

    @Test
    fun ignoresMarkupHeadScriptsAndStylesButSeesEntities() {
        val chapters = book(
            "<style>.rabbit{}</style><script>var rabbit</script><p>Cur<i>iou</i>ser &amp; cur&#105;ouser&nbsp;&#x21;</p>",
        )

        assertTrue(BookSearch.search(chapters, "rabbit").hits.isEmpty())
        assertEquals(1, BookSearch.search(chapters, "curiouser & curiouser !").hits.size)
    }

    @Test
    fun collapsesWhitespaceInTextAndQuery() {
        val chapters = book("<p>down\n   the\trabbit-hole</p>")

        assertEquals(1, BookSearch.search(chapters, "the   rabbit").hits.size)
    }

    @Test
    fun snippetCentresTheMatchAndMarksIt() {
        val long = "word ".repeat(30)
        val hit = BookSearch.search(book("<p>$long Mad\n Hatter $long</p>"), "mad hatter").hits.single()

        assertEquals("Mad Hatter", hit.snippet.substring(hit.matchStart, hit.matchEnd))
        assertTrue(hit.snippet.startsWith("…"))
        assertTrue(hit.snippet.endsWith("…"))
        assertFalse(hit.snippet.contains('\n'))
    }

    @Test
    fun stopsAtTheLimitAndSaysSo() {
        val result = BookSearch.search(book("<p>${"tea ".repeat(20)}</p>"), "tea", limit = 5)

        assertEquals(5, result.hits.size)
        assertTrue(result.truncated)
    }

    @Test(expected = CancellationException::class)
    fun cancellationStopsTheSearch() {
        var chaptersChecked = 0
        BookSearch.search(book("<p>a b</p>", "<p>c d</p>"), "ab", checkCancelled = {
            chaptersChecked += 1
            if (chaptersChecked == 2) throw CancellationException("cancelled")
        })
    }
}
