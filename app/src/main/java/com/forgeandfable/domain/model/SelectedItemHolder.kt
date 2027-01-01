package com.forgeandfable.domain.model

import com.forgeandfable.data.local.entity.LibraryItemEntity
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Lightweight singleton that holds the currently-selected book detail
 * item for passing between ViewModels during navigation.
 *
 * Used when a search result is tapped — the DiscoverViewModel sets
 * this, and the BookDetailViewModel reads it to show metadata without
 * needing the item to be in the Room database.
 */
@Singleton
class SelectedItemHolder @Inject constructor() {
    @Volatile
    var item: LibraryItemEntity? = null

    /** The media type filter used during discover search. Null means auto-detect from item. */
    @Volatile
    var searchMediaFilter: String? = null

    companion object {
        /**
         * Detail route id for a catalogue result that is not in the library.
         * Room ids start at 1, so this never matches a saved book.
         */
        const val CATALOGUE_ITEM_ID = -1L

        fun detailRouteId(item: LibraryItemEntity): Long =
            item.id.takeIf { it > 0 } ?: CATALOGUE_ITEM_ID
    }
}
