package com.forgeandfable.ui.screens.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test

class StorageStateTest {
    @Test
    fun clearAllCountsDownloadsButNotImports() {
        val state = StorageState(
            downloadedItems = listOf(
                StorageItemState(id = 1, title = "Imported PDF", format = "PDF", sizeBytes = 100, paths = emptyList(), isImported = true),
                StorageItemState(id = 2, title = "Downloaded M4B", format = "M4B", sizeBytes = 200, paths = emptyList()),
            ),
        )

        assertEquals(1, state.clearableItemCount)
        assertEquals("1 download", state.clearableItemLabel)
        assertEquals("0 downloads", StorageState().clearableItemLabel)
    }

    @Test
    fun headerCountsImportsApartFromDownloads() {
        val state = StorageState(
            downloadedItemCount = 2,
            downloadedItems = listOf(
                StorageItemState(id = 1, title = "giftofmagi", format = "M4B", sizeBytes = 100, paths = emptyList(), isImported = true),
                StorageItemState(id = 2, title = "Alice", format = "M4B", sizeBytes = 200, paths = emptyList()),
            ),
        )

        assertEquals("1 downloaded · 1 imported · 0 active", state.countSummary)
        assertEquals("0 downloaded · 0 active", StorageState().countSummary)
    }

    @Test
    fun clearAllSummaryAddsUpToTheRowsListed() {
        val mb = 1024L * 1024L
        val download = StorageItemState(id = 2, title = "Alice", format = "M4B", sizeBytes = 80 * mb, paths = emptyList())
        val imported = StorageItemState(id = 1, title = "giftofmagi", format = "M4B", sizeBytes = 5 * mb, paths = emptyList(), isImported = true)

        // No leftovers: reads as before.
        val clean = StorageState(downloadedItems = listOf(imported, download), clearableSizeBytes = 80 * mb)
        assertEquals(
            "1 download and 80.0 MB will be removed from this device. Library entries stay in your library. Imported files are kept.",
            clean.clearAllSummary,
        )

        // One download plus an unlinked copy of the same size.
        val withCopy = clean.copy(clearableSizeBytes = 160 * mb, unlinkedFiles = listOf("/x/Alice (2).m4b"), unlinkedSizeBytes = 80 * mb)
        assertEquals(
            "1 download (80.0 MB) and 80.0 MB of unlinked files will be removed from this device. " +
                "Library entries stay in your library. Imported files are kept.",
            withCopy.clearAllSummary,
        )
        assertEquals("1 file", withCopy.unlinkedFileLabel)

        // Only leftovers: Clear all is still offered, and says what it removes.
        val onlyCopy = StorageState(downloadedItems = listOf(imported), clearableSizeBytes = 80 * mb, unlinkedFiles = listOf("a", "b"), unlinkedSizeBytes = 80 * mb)
        assertTrue(onlyCopy.canClearAll)
        assertEquals("2 files", onlyCopy.unlinkedFileLabel)
        assertTrue(onlyCopy.clearAllSummary.startsWith("80.0 MB of unlinked files will be removed"))
        assertFalse(StorageState(downloadedItems = listOf(imported)).canClearAll)
    }
}
