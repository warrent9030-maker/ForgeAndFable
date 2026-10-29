package com.forgeandfable.ui.screens.settings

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
}
