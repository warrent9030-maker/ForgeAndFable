package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.CollectionItemCrossRef
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryCollectionsMapperTest {
    @Test
    fun shelvesForHidesEmptyCollectionsAndOrdersItemsByAddedAt() {
        val collections = listOf(
            CollectionEntity(id = 1L, name = "Favorites", sortOrder = 0),
            CollectionEntity(id = 2L, name = "Empty", sortOrder = 1),
        )
        val refs = listOf(
            CollectionItemCrossRef(collectionId = 1L, libraryItemId = 1L, addedAt = 100L),
            CollectionItemCrossRef(collectionId = 1L, libraryItemId = 2L, addedAt = 200L),
        )

        val shelves = LibraryCollectionsMapper.shelvesFor(
            collections = collections,
            refs = refs,
            items = listOf(item(1L, "First"), item(2L, "Second")),
        )

        assertEquals(listOf("Favorites"), shelves.map { it.collection.name })
        assertEquals(listOf("Second", "First"), shelves.single().items.map { it.item.title })
    }

    @Test
    fun shelvesForIgnoresDuplicateRefsAndDeletedLibraryItems() {
        val collection = CollectionEntity(id = 1L, name = "Favorites")
        val refs = listOf(
            CollectionItemCrossRef(collectionId = 1L, libraryItemId = 1L, addedAt = 300L),
            CollectionItemCrossRef(collectionId = 1L, libraryItemId = 1L, addedAt = 200L),
            CollectionItemCrossRef(collectionId = 1L, libraryItemId = 99L, addedAt = 100L),
        )

        val shelves = LibraryCollectionsMapper.shelvesFor(
            collections = listOf(collection),
            refs = refs,
            items = listOf(item(1L, "Only")),
        )

        assertEquals(listOf("Only"), shelves.single().items.map { it.item.title })
    }

    private fun item(id: Long, title: String) = LibraryWithProgress(
        item = LibraryItemEntity(
            id = id,
            title = title,
            author = "Author",
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.LOCAL,
            sourceId = "local-$id",
        ),
        progress = null,
    )
}
