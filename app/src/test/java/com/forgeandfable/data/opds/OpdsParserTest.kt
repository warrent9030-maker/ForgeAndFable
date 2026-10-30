package com.forgeandfable.data.opds

import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.ui.screens.opds.formatsLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpdsParserTest {
    @Test
    fun `navigation feed keeps entries that lead somewhere, resolving relative links`() {
        val feed = OpdsParser.parseFeed(fixture("navigation.xml"), "https://books.example.com/opds/root.xml")

        assertEquals("Warren's Library", feed.title)
        assertEquals(listOf("Recently added", "Authors"), feed.entries.map { it.title })
        val recent = feed.entries[0]
        assertFalse(recent.isBook)
        assertEquals("https://books.example.com/opds/new", recent.navigationUrl)
        assertEquals("The latest books", recent.summary)
        // No rel at all, as some servers write it, and a path relative to the feed.
        assertEquals("https://books.example.com/opds/authors/", feed.entries[1].navigationUrl)
        assertEquals("https://books.example.com/opds/?page=2", feed.nextUrl)
        assertEquals(OpdsSearch.Description("https://books.example.com/opds/osd"), feed.search)
    }

    @Test
    fun `acquisition feed lists books with the formats the app opens`() {
        val feed = OpdsParser.parseFeed(fixture("acquisition.xml"), "https://books.example.com/opds/new")

        assertEquals(3, feed.entries.size)
        val pride = feed.entries[0]
        assertTrue(pride.isBook)
        assertNull(pride.navigationUrl)
        assertEquals(listOf("Jane Austen"), pride.authors)
        assertEquals("https://books.example.com/opds/cover/1", pride.coverUrl)
        assertEquals("https://books.example.com/opds/thumb/1", pride.thumbnailUrl)
        // Kobo's kepub is skipped; buying isn't downloading; MIME parameters are ignored.
        assertEquals(
            listOf(
                OpdsAcquisition("https://books.example.com/opds/download/1/epub/", "application/epub+zip", MediaFormat.EPUB, "EPUB (with images)"),
                OpdsAcquisition("https://cdn.example.org/pp.pdf", "application/pdf", MediaFormat.PDF),
            ),
            pride.acquisitions,
        )
        assertEquals("Tom & Jerry\nSecond’s line", pride.summary)

        val omens = feed.entries[1]
        assertEquals("Terry Pratchett, Neil Gaiman", omens.authorLine)
        assertEquals("An angel and a demon.", omens.summary)
        assertEquals(listOf(MediaFormat.M4B, MediaFormat.AZW3), omens.acquisitions.map { it.format })
        // Only a thumbnail: it serves as the cover too.
        assertEquals("https://books.example.com/opds/thumb/2", omens.coverUrl)

        val comic = feed.entries[2]
        assertTrue(comic.isBook)
        assertTrue(comic.acquisitions.isEmpty())
        assertEquals("EPUB · PDF", pride.formatsLine())
        assertEquals("No format this app opens", comic.formatsLine())
    }

    @Test
    fun `pagination link resolves against the page it came from`() {
        val feed = OpdsParser.parseFeed(fixture("acquisition.xml"), "https://books.example.com/opds/new")

        assertEquals("https://books.example.com/opds/new?page=2", feed.nextUrl)
    }

    @Test
    fun `atom search template becomes absolute without mangling its placeholders`() {
        val feed = OpdsParser.parseFeed(fixture("acquisition.xml"), "https://books.example.com/opds/new")
        val template = (feed.search as OpdsSearch.Template).template

        assertEquals("https://books.example.com/opds/search?q={searchTerms}&page={startPage?}", template)
        assertEquals(
            "https://books.example.com/opds/search?q=jane%20austen%20%26%20co&page=",
            OpdsParser.fillSearchTemplate(template, "  jane austen & co "),
        )
    }

    @Test
    fun `opensearch description yields its atom template`() {
        val template = OpdsParser.parseOpenSearchTemplate(fixture("opensearch.xml"), "https://books.example.com/opds/osd")

        assertEquals("https://books.example.com/opds/search/{searchTerms}?start={startIndex?}", template)
        assertEquals(
            "https://books.example.com/opds/search/Good%20Omens?start=",
            OpdsParser.fillSearchTemplate(template!!, "Good Omens"),
        )
    }

    @Test
    fun `plain http links in a feed are tried over https`() {
        val xml = """
            <OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/">
              <Url type="application/atom+xml" template="http://m.gutenberg.org/ebooks/search.opds/?query={searchTerms}"/>
            </OpenSearchDescription>
        """.trimIndent()
        val feed = """
            <feed xmlns="http://www.w3.org/2005/Atom"><title>T</title>
              <entry><title>Book</title>
                <link rel="http://opds-spec.org/acquisition" href="http://books.example.com:8080/b.epub" type="application/epub+zip"/>
              </entry>
            </feed>
        """.trimIndent()

        assertEquals(
            "https://m.gutenberg.org/ebooks/search.opds/?query={searchTerms}",
            OpdsParser.parseOpenSearchTemplate(xml, "https://www.gutenberg.org/catalog/osd-books.xml"),
        )
        assertEquals(
            "https://books.example.com:8080/b.epub",
            OpdsParser.parseFeed(feed, "https://books.example.com/opds").entries.single().acquisitions.single().url,
        )
    }

    @Test
    fun `single entry document is a one-book feed`() {
        val xml = """
            <entry xmlns="http://www.w3.org/2005/Atom">
              <title>Emma</title>
              <link rel="http://opds-spec.org/acquisition" href="emma.epub" type="application/epub+zip"/>
            </entry>
        """.trimIndent()

        val feed = OpdsParser.parseFeed(xml, "https://books.example.com/opds/book/7")

        assertEquals("Emma", feed.title)
        assertEquals("https://books.example.com/opds/book/emma.epub", feed.entries.single().acquisitions.single().url)
    }

    @Test
    fun `html pages, rss and other xml are not opds`() {
        val notOpds = listOf(
            "<!DOCTYPE html><html><head><title>Login</title></head><body><p>Sign in</p></body></html>",
            """<?xml version="1.0"?><rss version="2.0"><channel><title>News</title></channel></rss>""",
            "plain text, not xml",
            "",
        )
        notOpds.forEach { body ->
            val error = runCatching { OpdsParser.parseFeed(body, "https://books.example.com/opds") }.exceptionOrNull()
            assertEquals(body, OpdsError.NOT_OPDS, (error as? OpdsException)?.error)
        }
    }

    @Test
    fun `entity declarations are refused`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE feed [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
            <feed xmlns="http://www.w3.org/2005/Atom"><title>&xxe;</title></feed>
        """.trimIndent()

        val error = runCatching { OpdsParser.parseFeed(xml, "https://books.example.com/opds") }.exceptionOrNull()

        assertEquals(OpdsError.NOT_OPDS, (error as? OpdsException)?.error)
    }

    @Test
    fun `links to other schemes are dropped`() {
        val xml = """
            <feed xmlns="http://www.w3.org/2005/Atom"><title>T</title>
              <entry><title>Local</title>
                <link rel="http://opds-spec.org/acquisition" href="file:///sdcard/book.epub" type="application/epub+zip"/>
                <link rel="http://opds-spec.org/acquisition" href="javascript:alert(1)" type="application/pdf"/>
              </entry>
            </feed>
        """.trimIndent()

        val entry = OpdsParser.parseFeed(xml, "https://books.example.com/opds").entries.single()

        assertTrue(entry.isBook)
        assertTrue(entry.acquisitions.isEmpty())
    }

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResourceAsStream("/opds/$name")) { "missing fixture $name" }
            .use { it.readBytes().toString(Charsets.UTF_8) }
}
