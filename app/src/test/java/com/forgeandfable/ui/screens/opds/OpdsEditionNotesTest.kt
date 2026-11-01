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

    /** lens ux-2026-11-01-3: Gutenberg's search lists four "Dracula · Bram Stoker" folders. */
    @Test
    fun `same-title folders are told apart by where they lead`() {
        fun folder(id: String) = OpdsEntry(
            title = "Dracula",
            summary = "Bram Stoker",
            navigationUrl = "https://www.gutenberg.org/ebooks/$id.opds",
        )
        val entries = listOf(folder("345"), folder("45839"), folder("19797"), OpdsEntry(title = "Dracula's Guest", summary = "Bram Stoker", navigationUrl = "https://www.gutenberg.org/ebooks/10150.opds"), folder("6534"))

        assertEquals(listOf("#345", "#45839", "#19797", null, "#6534"), editionNotes(entries))
    }

    @Test
    fun `folders that their summaries already tell apart get no extra line`() {
        val entries = listOf(
            OpdsEntry(title = "Fiction", summary = "Novels", navigationUrl = "https://books.example.com/a"),
            OpdsEntry(title = "Fiction", summary = "Short stories", navigationUrl = "https://books.example.com/b"),
        )

        assertEquals(listOf<String?>(null, null), editionNotes(entries))
    }
}
