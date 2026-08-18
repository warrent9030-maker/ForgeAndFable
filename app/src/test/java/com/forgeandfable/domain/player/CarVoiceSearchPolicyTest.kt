package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CarVoiceSearchPolicyTest {
    private val hobbit = item(1, "The Hobbit", "J.R.R. Tolkien")
    private val dune = item(2, "Dune", "Frank Herbert")
    private val ebook = item(3, "Dune Encyclopedia", "Willis McNelly").copy(mediaType = MediaType.EBOOK)
    private val library = listOf(hobbit, dune, ebook)

    @Test
    fun prefersExactTitleMatchOverPartialAuthorOrTitle() {
        assertEquals(dune, CarVoiceSearchPolicy.match("Dune", library))
    }

    @Test
    fun matchesPartialTitleThenAuthorAndIgnoresEbooks() {
        assertEquals(hobbit, CarVoiceSearchPolicy.match("hobbit", library))
        assertEquals(hobbit, CarVoiceSearchPolicy.match("tolkien", library))
        assertNull(CarVoiceSearchPolicy.match("Encyclopedia", library))
    }

    @Test
    fun blankOrUnknownQueryDoesNotPickABook() {
        assertNull(CarVoiceSearchPolicy.match("   ", library))
        assertNull(CarVoiceSearchPolicy.match("unmatched query", library))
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
