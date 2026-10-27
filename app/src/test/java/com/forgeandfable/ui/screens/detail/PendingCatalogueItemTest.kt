package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingCatalogueItemTest {
    private val shown = item("Smash")
    private val fresh = item("Dune")

    @Test
    fun aFreshHandOverWins() {
        assertEquals(
            fresh,
            BookDetailViewModel.pendingCatalogueItem(fresh, shown, shownForItemId = -1, requestedItemId = -1),
        )
    }

    @Test
    fun returningToTheSameEntryKeepsTheShownBook() {
        assertEquals(
            shown,
            BookDetailViewModel.pendingCatalogueItem(null, shown, shownForItemId = -1, requestedItemId = -1),
        )
    }

    @Test
    fun aDifferentIdIsNotGivenTheShownBook() {
        assertNull(BookDetailViewModel.pendingCatalogueItem(null, shown, shownForItemId = -1, requestedItemId = 3))
    }

    @Test
    fun aFirstLoadWithNothingHandedOverFindsNothing() {
        assertNull(BookDetailViewModel.pendingCatalogueItem(null, null, shownForItemId = null, requestedItemId = -1))
    }

    private fun item(title: String) = LibraryItemEntity(
        title = title,
        author = "Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.AUDIBLE,
        sourceId = title,
    )
}
