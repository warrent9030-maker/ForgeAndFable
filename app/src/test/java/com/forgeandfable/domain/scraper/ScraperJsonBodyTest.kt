package com.forgeandfable.domain.scraper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ScraperJsonBodyTest {

    @Test
    fun looksLikeHtmlDetectsCommonDocumentStarts() {
        assertTrue(ScraperJsonBody.looksLikeHtml("<!DOCTYPE html><html><body>ok</body></html>"))
        assertTrue(ScraperJsonBody.looksLikeHtml("  <html lang=\"en\">"))
        assertTrue(ScraperJsonBody.looksLikeHtml("<HEAD><title>x</title></HEAD>"))
        assertFalse(ScraperJsonBody.looksLikeHtml("""{"results":[]}"""))
        assertFalse(ScraperJsonBody.looksLikeHtml("not markup"))
    }

    @Test
    fun parseRejectsHtmlWithClearMessage() {
        try {
            ScraperJsonBody.parse("<!DOCTYPE html><html><body>AudiobookBay</body></html>")
            fail("Expected HTML rejection")
        } catch (e: IllegalStateException) {
            assertEquals(ScraperJsonBody.HTML_INSTEAD_OF_JSON_MESSAGE, e.message)
        }
    }

    @Test
    fun parseAcceptsJsonPayload() {
        val element = ScraperJsonBody.parse("""{"results":[{"title":"Dune"}]}""")
        assertTrue(element.toString().contains("Dune"))
    }

    @Test
    fun parseWrapsMalformedJson() {
        try {
            ScraperJsonBody.parse("{not-json")
            fail("Expected parse failure")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("JSON parse failed"))
        }
    }
}
