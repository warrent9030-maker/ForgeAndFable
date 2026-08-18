package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarSearchPolicyTest {
    private val dune = item(1, "Dune", "Frank Herbert")
    private val duneMessiah = item(2, "Dune Messiah", "Frank Herbert")
    private val hobbit = item(3, "The Hobbit", "J.R.R. Tolkien")
    private val ebook = item(4, "Dune Encyclopedia", "Willis McNelly").copy(mediaType = MediaType.EBOOK)
    private val library = listOf(duneMessiah, dune, hobbit, ebook)

    @Test
    fun `returns every match rather than only the best one`() {
        assertEquals(listOf(dune, duneMessiah), CarSearchPolicy.search("Dune", library))
    }

    @Test
    fun `exact title outranks partial title`() {
        val results = CarSearchPolicy.search("Dune", library)
        assertEquals(dune, results.first())
    }

    @Test
    fun `author match is included and ranked last`() {
        // Both share an author, so both rank equally and stable sorting keeps
        // them in library order.
        assertEquals(listOf(duneMessiah, dune), CarSearchPolicy.search("Herbert", library))
        assertEquals(listOf(hobbit), CarSearchPolicy.search("Tolkien", library))
    }

    @Test
    fun `ebooks are excluded from car results`() {
        assertTrue(CarSearchPolicy.search("Encyclopedia", library).isEmpty())
        assertTrue(CarSearchPolicy.search("Dune", library).none { it.mediaType == MediaType.EBOOK })
    }

    @Test
    fun `blank query returns nothing`() {
        assertTrue(CarSearchPolicy.search("   ", library).isEmpty())
        assertTrue(CarSearchPolicy.search("", library).isEmpty())
    }

    @Test
    fun `unmatched query returns nothing`() {
        assertTrue(CarSearchPolicy.search("no such book", library).isEmpty())
    }

    @Test
    fun `matching is case and whitespace insensitive`() {
        assertEquals(dune, CarSearchPolicy.search("  dUnE  ", library).first())
    }

    private fun item(id: Long, title: String, author: String) = LibraryItemEntity(
        id = id,
        title = title,
        author = author,
        coverUrl = null,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "source-$id",
    )
}
