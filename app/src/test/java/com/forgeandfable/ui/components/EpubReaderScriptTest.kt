package com.forgeandfable.ui.components

import com.forgeandfable.data.local.entity.HighlightEntity
import com.forgeandfable.domain.reader.EpubTextLocator
import com.forgeandfable.domain.reader.HighlightColor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubReaderScriptTest {
    @Test
    fun parsesACapturedSelection() {
        assertEquals(
            EpubSelection(start = 12, end = 40, text = "Curiouser and curiouser!"),
            parseEpubSelection("""{"start":12,"end":40,"text":"  Curiouser and curiouser!\n"}"""),
        )
    }

    @Test
    fun rejectsEmptyOrMalformedSelections() {
        assertNull(parseEpubSelection(null))
        assertNull(parseEpubSelection("null"))
        assertNull(parseEpubSelection(""))
        assertNull(parseEpubSelection("not json"))
        assertNull(parseEpubSelection("""{"start":5,"end":5,"text":"x"}"""))
        assertNull(parseEpubSelection("""{"start":1,"end":5,"text":"   "}"""))
        assertNull(parseEpubSelection("""{"start":1,"end":5}"""))
        assertNull(parseEpubSelection("""{"start":"a","end":5,"text":"x"}"""))
    }

    @Test
    fun highlightsJsonCarriesOnlyThisChapterWithOffsetsForSelectionHighlights() {
        val selected = HighlightEntity(
            id = 7L,
            libraryItemId = 1L,
            chapterIndex = 2,
            selectedText = "a \"quoted\" line",
            locator = EpubTextLocator(2, 100, 115).encode(),
            color = "green",
        )
        val legacy = HighlightEntity(
            id = 8L,
            libraryItemId = 1L,
            chapterIndex = 2,
            selectedText = "typed by hand",
            locator = "chapter:2;scroll:0.3",
            color = "",
        )
        val otherChapter = selected.copy(id = 9L, chapterIndex = 3, locator = EpubTextLocator(3, 1, 4).encode())

        val entries = Json.parseToJsonElement(epubHighlightsJson(listOf(selected, legacy, otherChapter), 2))
            .jsonArray.map { it.jsonObject }

        assertEquals(listOf(7L, 8L), entries.map { it.getValue("id").jsonPrimitive.long })
        val first: JsonObject = entries[0]
        assertEquals("a \"quoted\" line", first.getValue("text").jsonPrimitive.content)
        assertEquals("100", first.getValue("start").jsonPrimitive.content)
        assertEquals("115", first.getValue("end").jsonPrimitive.content)
        assertEquals(HighlightColor.GREEN.cssFill, first.getValue("fill").jsonPrimitive.content)
        // Typed-in highlights have no offsets, so the page finds them by text.
        assertFalse(entries[1].containsKey("start"))
        assertEquals(HighlightColor.YELLOW.cssFill, entries[1].getValue("fill").jsonPrimitive.content)
    }

    @Test
    fun contentSecurityPolicyOnlyAllowsTheNoncedScriptAndNoNetwork() {
        val csp = epubContentSecurityPolicy("abc123")

        assertTrue(csp.contains("default-src 'none'"))
        assertTrue(csp.contains("script-src 'nonce-abc123';"))
        assertFalse(csp.substringAfter("script-src").substringBefore(";").contains("unsafe"))
        assertTrue(csp.contains("frame-src 'none'"))
        assertFalse(csp.contains("http://"))
    }

    @Test
    fun pageScriptTalksOnlyToTheNamedBridge() {
        assertTrue(EPUB_READER_SCRIPT.contains("window.$EPUB_BRIDGE_NAME"))
        assertFalse(EPUB_READER_SCRIPT.contains("fetch("))
        assertFalse(EPUB_READER_SCRIPT.contains("XMLHttpRequest"))
    }
}
