package com.forgeandfable.ui.screens.opds

import com.forgeandfable.data.opds.OpdsAcquisition
import com.forgeandfable.data.opds.OpdsEntry
import com.forgeandfable.domain.model.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Test

/** Lens ux-2026-10-30-2: editions sharing a title read differently on their cards. */
class OpdsEditionNotesTest {
    private fun book(title: String, summary: String? = null, vararg labels: String) = OpdsEntry(
        title = title,
        authors = listOf("Stoker, Bram"),
        summary = summary,
        isBook = true,
        acquisitions = labels.mapIndexed { i, label ->
            OpdsAcquisition("https://books.example.com/$title/$i", "application/epub+zip", MediaFormat.EPUB, label)
        },
    )

    @Test
    fun `gutenberg editions are told apart by the first line of their summary`() {
        val entries = listOf(
            book("Dracula", "This edition had all images removed.\nTitle:\nDracula", "EPUB (older e-readers, no images)", "Kindle (no images)"),
            book("Dracula", "This edition has images.\nTitle:\nDracula", "EPUB3 (E-readers incl. Send-to-Kindle)", "EPUB (older e-readers)"),
        )

        assertEquals(listOf("This edition had all images removed.", "This edition has images."), editionNotes(entries))
    }

    @Test
    fun `without telling summaries the download labels are used`() {
        val entries = listOf(
            book("Dracula", "Same blurb", "EPUB (no images)"),
            book("Dracula", "Same blurb", "EPUB (with images)", "Kindle"),
        )

        assertEquals(listOf("EPUB (no images)", "EPUB (with images) · Kindle"), editionNotes(entries))
    }

    @Test
    fun `books with titles of their own, navigation rows and true duplicates get no line`() {
        val entries = listOf(
            book("Dracula", "A"),
            book("Emma", "B"),
            OpdsEntry(title = "Dracula", navigationUrl = "https://books.example.com/more"),
            book("Persuasion", "Same", "EPUB"),
            book("Persuasion", "Same", "EPUB"),
        )

        assertEquals(listOf<String?>(null, null, null, null, null), editionNotes(entries))
    }

    @Test
    fun `titles match regardless of case and spacing`() {
        val entries = listOf(book("Dracula ", "One"), book("dracula", "Two"))

        assertEquals(listOf("One", "Two"), editionNotes(entries))
    }
}
