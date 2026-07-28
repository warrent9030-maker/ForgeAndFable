package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class PeopleFilteringTest {
    @Test fun `splitPeople normalizes delimiters and whitespace`() {
        assertEquals(listOf("Alice", "Bob", "Carol"), splitPeople(" Alice; Bob,\nCarol "))
    }

    @Test fun `person filtering uses exact case insensitive tokens`() {
        val alice = item(1, "Alice Smith, Bob Jones")
        val alicia = item(2, "Alicia Smith")
        assertEquals(listOf(1L), filterItemsByPerson(listOf(alice, alicia), "alice smith") { it.narrator }.map { it.id })
    }

    private fun item(id: Long, narrator: String) = LibraryItemEntity(
        id = id, title = "Title $id", author = "Author", narrator = narrator,
        mediaType = MediaType.AUDIOBOOK, format = MediaFormat.MP3, source = ContentSource.LOCAL,
    )
}
