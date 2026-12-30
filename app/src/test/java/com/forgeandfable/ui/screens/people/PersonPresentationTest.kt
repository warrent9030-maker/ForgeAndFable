package com.forgeandfable.ui.screens.people

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonPresentationTest {

    @Test fun `personRoleLabel maps narrator case insensitively and defaults to author`() {
        assertEquals("Author", personRoleLabel("author"))
        assertEquals("Narrator", personRoleLabel("narrator"))
        assertEquals("Narrator", personRoleLabel("NARRATOR"))
        assertEquals("Author", personRoleLabel(""))
        assertEquals("Author", personRoleLabel("unknown"))
    }

    @Test fun `personDetailSubtitle counts titles pluralized and suppresses count on error`() {
        assertEquals("Author", personDetailSubtitle("author", 0, false))
        assertEquals("Author · 1 title", personDetailSubtitle("author", 1, false))
        assertEquals("Author · 3 titles", personDetailSubtitle("author", 3, false))
        assertEquals("Narrator · 1 title", personDetailSubtitle("narrator", 1, false))
        assertEquals("Narrator · 4 titles", personDetailSubtitle("narrator", 4, false))
        assertEquals("Author", personDetailSubtitle("author", 3, true))
        assertEquals("Narrator", personDetailSubtitle("narrator", 0, true))
    }

    @Test fun `personItemSecondaryLine on author view uses narrator without repeating author`() {
        val item = item(narrator = "Narrator One", seriesName = "Chronicles", seriesNumber = 2.0)
        assertEquals("Narrated by Narrator One · Chronicles #2", personItemSecondaryLine("author", item))

        assertEquals(
            "Narrated by Narrator One",
            personItemSecondaryLine("author", item(narrator = "Narrator One")),
        )
        assertNull(personItemSecondaryLine("author", item(narrator = "")))
        assertEquals(
            "Chronicles #2.5",
            personItemSecondaryLine("author", item(narrator = "", seriesName = "Chronicles", seriesNumber = 2.5)),
        )
        assertEquals(
            "Chronicles",
            personItemSecondaryLine("author", item(narrator = "", seriesName = "Chronicles")),
        )
    }

    @Test fun `personItemSecondaryLine on narrator view uses author and formatted series`() {
        val item = item(author = "Author One", seriesName = "Chronicles", seriesNumber = 3.0)
        assertEquals("Author One · Chronicles #3", personItemSecondaryLine("narrator", item))
        assertEquals("Author One", personItemSecondaryLine("narrator", item(author = "Author One")))
        assertNull(personItemSecondaryLine("narrator", item(author = "  ")))
    }

    @Test fun `personMediaTypeLabel labels audiobook and ebook`() {
        assertEquals("Audiobook", personMediaTypeLabel(MediaType.AUDIOBOOK))
        assertEquals("Ebook", personMediaTypeLabel(MediaType.EBOOK))
    }

    @Test fun `peopleBrowseSections suppresses empty sections and includes counts`() {
        val both = peopleBrowseSections(listOf("A", "B"), listOf("C"))
        assertEquals("Authors (2)", both.authorsHeading)
        assertEquals("Narrators (1)", both.narratorsHeading)
        assertTrue(both.hasSections)

        val authorsOnly = peopleBrowseSections(listOf("A"), emptyList())
        assertEquals("Authors (1)", authorsOnly.authorsHeading)
        assertNull(authorsOnly.narratorsHeading)
        assertTrue(authorsOnly.hasSections)

        val narratorsOnly = peopleBrowseSections(emptyList(), listOf("C", "D"))
        assertNull(narratorsOnly.authorsHeading)
        assertEquals("Narrators (2)", narratorsOnly.narratorsHeading)
        assertTrue(narratorsOnly.hasSections)

        val empty = peopleBrowseSections(emptyList(), emptyList())
        assertNull(empty.authorsHeading)
        assertNull(empty.narratorsHeading)
        assertFalse(empty.hasSections)
    }

    private fun item(
        author: String = "Author One",
        narrator: String = "",
        seriesName: String = "",
        seriesNumber: Double? = null,
        mediaType: MediaType = MediaType.AUDIOBOOK,
    ) = LibraryItemEntity(
        id = 1L,
        title = "Title",
        author = author,
        narrator = narrator,
        seriesName = seriesName,
        seriesNumber = seriesNumber,
        mediaType = mediaType,
        format = MediaFormat.MP3,
        source = ContentSource.LOCAL,
    )
}
