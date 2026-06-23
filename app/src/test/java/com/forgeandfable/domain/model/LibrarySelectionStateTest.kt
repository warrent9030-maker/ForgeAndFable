package com.forgeandfable.domain.model

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.screens.home.LibraryDisplayEntry
import com.forgeandfable.ui.screens.home.LibrarySeriesShelf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibrarySelectionStateTest {

    @Test
    fun selectedCountForBooksOnly() {
        val entries = listOf(
            bookEntry(id = 1L),
            bookEntry(id = 2L),
            bookEntry(id = 3L),
        )
        val state = LibrarySelectionState(
            isActive = true,
            selectedItemIds = setOf(1L, 2L),
        )
        assertEquals(2, state.selectedCount(entries))
    }

    @Test
    fun selectedCountForSeriesExpandsItems() {
        val entries = listOf(
            seriesEntry(
                name = "Saga",
                items = listOf(bookItem(id = 1L), bookItem(id = 2L)),
            ),
            bookEntry(id = 3L),
        )
        val state = LibrarySelectionState(
            isActive = true,
            selectedSeriesNames = setOf("Saga"),
        )
        assertEquals(2, state.selectedCount(entries))
    }

    @Test
    fun selectedCountCombinesBooksAndSeries() {
        val entries = listOf(
            seriesEntry(
                name = "Saga",
                items = listOf(bookItem(id = 1L), bookItem(id = 2L)),
            ),
            bookEntry(id = 3L),
        )
        val state = LibrarySelectionState(
            isActive = true,
            selectedItemIds = setOf(3L),
            selectedSeriesNames = setOf("Saga"),
        )
        assertEquals(3, state.selectedCount(entries))
    }

    @Test
    fun isSelectedForBook() {
        val entry = bookEntry(id = 5L)
        val state = LibrarySelectionState(selectedItemIds = setOf(5L))
        assertTrue(state.isSelected(entry))
    }

    @Test
    fun isSelectedForSeries() {
        val entry = seriesEntry(name = "Fantasy", items = emptyList())
        val state = LibrarySelectionState(selectedSeriesNames = setOf("Fantasy"))
        assertTrue(state.isSelected(entry))
    }

    @Test
    fun canSelectAllWhenNotAllSelected() {
        val entries = listOf(bookEntry(id = 1L), bookEntry(id = 2L))
        val state = LibrarySelectionState(selectedItemIds = setOf(1L))
        assertTrue(state.canSelectAll(entries))
    }

    @Test
    fun cannotSelectAllWhenAllSelected() {
        val entries = listOf(bookEntry(id = 1L), bookEntry(id = 2L))
        val state = LibrarySelectionState(selectedItemIds = setOf(1L, 2L))
        assertFalse(state.canSelectAll(entries))
    }

    @Test
    fun toggleBookAddsAndRemoves() {
        val state = LibrarySelectionState()
        val afterAdd = state.toggleBook(1L)
        assertEquals(setOf(1L), afterAdd.selectedItemIds)
        val afterRemove = afterAdd.toggleBook(1L)
        assertEquals(emptySet<Long>(), afterRemove.selectedItemIds)
    }

    @Test
    fun toggleSeriesAddsAndRemoves() {
        val state = LibrarySelectionState()
        val afterAdd = state.toggleSeries("Saga")
        assertEquals(setOf("Saga"), afterAdd.selectedSeriesNames)
        val afterRemove = afterAdd.toggleSeries("Saga")
        assertEquals(emptySet<String>(), afterRemove.selectedSeriesNames)
    }

    @Test
    fun selectAllSelectsEverything() {
        val entries = listOf(
            bookEntry(id = 1L),
            seriesEntry(name = "Saga", items = listOf(bookItem(id = 2L))),
        )
        val state = LibrarySelectionState().selectAll(entries)
        assertEquals(setOf(1L), state.selectedItemIds)
        assertEquals(setOf("Saga"), state.selectedSeriesNames)
    }

    @Test
    fun clearSelectionsKeepsActiveState() {
        val state = LibrarySelectionState(
            isActive = true,
            selectedItemIds = setOf(1L),
            selectedSeriesNames = setOf("Saga"),
        )
        val cleared = state.clearSelections()
        assertTrue(cleared.isActive)
        assertEquals(emptySet<Long>(), cleared.selectedItemIds)
        assertEquals(emptySet<String>(), cleared.selectedSeriesNames)
    }

    @Test
    fun exitDisablesSelectionMode() {
        val state = LibrarySelectionState(isActive = true, selectedItemIds = setOf(1L))
        val exited = state.exit()
        assertFalse(exited.isActive)
        assertEquals(emptySet<Long>(), exited.selectedItemIds)
    }

    @Test
    fun hasSelectionWhenItemsSelected() {
        assertTrue(LibrarySelectionState(selectedItemIds = setOf(1L)).hasSelection)
        assertTrue(LibrarySelectionState(selectedSeriesNames = setOf("Saga")).hasSelection)
    }

    @Test
    fun noSelectionWhenEmpty() {
        assertFalse(LibrarySelectionState().hasSelection)
    }

    // --- helpers ---

    private fun bookItem(id: Long, title: String = "Book $id") = LibraryItemEntity(
        id = id,
        title = title,
        author = "Author",
        seriesName = "",
        mediaType = MediaType.EBOOK,
        format = MediaFormat.EPUB,
        source = ContentSource.LOCAL,
    )

    private fun bookEntry(id: Long) = LibraryDisplayEntry.Book(
        item = LibraryWithProgress(item = bookItem(id), progress = null),
    )

    private fun seriesEntry(name: String, items: List<LibraryItemEntity>) =
        LibraryDisplayEntry.Series(
            shelf = LibrarySeriesShelf(
                name = name,
                items = items.map { LibraryWithProgress(item = it, progress = null) },
            ),
        )
}
