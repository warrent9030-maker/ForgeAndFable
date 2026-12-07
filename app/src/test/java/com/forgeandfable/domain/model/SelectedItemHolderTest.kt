package com.forgeandfable.domain.model

import com.forgeandfable.data.local.entity.LibraryItemEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SelectedItemHolderTest {

    @Test
    fun aSavedBookKeepsItsLibraryId() {
        assertEquals(42L, SelectedItemHolder.detailRouteId(item(id = 42)))
    }

    @Test
    fun aCatalogueResultUsesTheCatalogueSentinel() {
        assertEquals(SelectedItemHolder.CATALOGUE_ITEM_ID, SelectedItemHolder.detailRouteId(item(id = 0)))
    }

    @Test
    fun theCatalogueSentinelCannotMatchARoomId() {
        assertTrue(SelectedItemHolder.CATALOGUE_ITEM_ID < 1L)
    }

    private fun item(id: Long) = LibraryItemEntity(
        id = id,
        title = "Dune",
        author = "Frank Herbert",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.AUDIBLE,
        sourceId = "dune",
    )
}
