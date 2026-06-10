package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.dao.LibraryWithProgress
import com.forgeandfable.data.local.entity.CollectionEntity
import com.forgeandfable.data.local.entity.CollectionItemCrossRef

object LibraryCollectionsMapper {
    fun shelvesFor(
        collections: List<CollectionEntity>,
        refs: List<CollectionItemCrossRef>,
        items: List<LibraryWithProgress>,
    ): List<LibraryCollectionShelf> {
        if (collections.isEmpty() || refs.isEmpty() || items.isEmpty()) return emptyList()
        val itemById = items.associateBy { it.item.id }
        val refsByCollection = refs.groupBy { it.collectionId }
        return collections.mapNotNull { collection ->
            val shelfItems = refsByCollection[collection.id]
                .orEmpty()
                .distinctBy { it.libraryItemId }
                .sortedByDescending { it.addedAt }
                .mapNotNull { itemById[it.libraryItemId] }
            if (shelfItems.isEmpty()) null else LibraryCollectionShelf(collection, shelfItems)
        }
    }
}
