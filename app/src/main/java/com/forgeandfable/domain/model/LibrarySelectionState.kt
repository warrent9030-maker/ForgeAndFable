package com.forgeandfable.domain.model

import com.forgeandfable.ui.screens.home.LibraryDisplayEntry

/**
 * Tracks which items are selected in the library view.
 * Works with both individual books and series shelves.
 */
data class LibrarySelectionState(
    /** True when the user has activated selection mode. */
    val isActive: Boolean = false,
    /** IDs of selected library items. */
    val selectedItemIds: Set<Long> = emptySet(),
    /** Names of selected series shelves (all items inside are considered selected). */
    val selectedSeriesNames: Set<String> = emptySet(),
) {
    val hasSelection: Boolean
        get() = selectedItemIds.isNotEmpty() || selectedSeriesNames.isNotEmpty()
}

fun LibrarySelectionState.selectedCount(entries: List<LibraryDisplayEntry>): Int {
    val explicitBooks = selectedItemIds.size
    val seriesBooks = entries.filterIsInstance<LibraryDisplayEntry.Series>()
        .filter { it.shelf.name in selectedSeriesNames }
        .sumOf { it.shelf.items.size }
    return explicitBooks + seriesBooks
}

fun LibrarySelectionState.isSelected(entry: LibraryDisplayEntry): Boolean = when (entry) {
    is LibraryDisplayEntry.Book -> entry.item.item.id in selectedItemIds
    is LibraryDisplayEntry.Series -> entry.shelf.name in selectedSeriesNames
}

fun LibrarySelectionState.canSelectAll(entries: List<LibraryDisplayEntry>): Boolean =
    selectedCount(entries) < totalSelectableCount(entries)

fun LibrarySelectionState.totalSelectableCount(entries: List<LibraryDisplayEntry>): Int =
    entries.sumOf { entry ->
        when (entry) {
            is LibraryDisplayEntry.Book -> 1
            is LibraryDisplayEntry.Series -> entry.shelf.items.size
        }
    }

/** Toggle a single book's selection. */
fun LibrarySelectionState.toggleBook(itemId: Long): LibrarySelectionState {
    val updated = selectedItemIds.toMutableSet()
    if (itemId in updated) updated.remove(itemId) else updated.add(itemId)
    return copy(selectedItemIds = updated)
}

/** Toggle an entire series shelf's selection. */
fun LibrarySelectionState.toggleSeries(seriesName: String): LibrarySelectionState {
    val updated = selectedSeriesNames.toMutableSet()
    if (seriesName in updated) updated.remove(seriesName) else updated.add(seriesName)
    return copy(selectedSeriesNames = updated)
}

/** Select every selectable item in the list. */
fun LibrarySelectionState.selectAll(entries: List<LibraryDisplayEntry>): LibrarySelectionState {
    val allBookIds = entries.filterIsInstance<LibraryDisplayEntry.Book>().map { it.item.item.id }.toSet()
    val allSeriesNames = entries.filterIsInstance<LibraryDisplayEntry.Series>().map { it.shelf.name }.toSet()
    return copy(
        selectedItemIds = allBookIds,
        selectedSeriesNames = allSeriesNames,
    )
}

/** Clear every selection but stay in selection mode (user can tap Clear again to exit). */
fun LibrarySelectionState.clearSelections(): LibrarySelectionState =
    copy(selectedItemIds = emptySet(), selectedSeriesNames = emptySet())

/** Exit selection mode entirely. */
fun LibrarySelectionState.exit(): LibrarySelectionState =
    LibrarySelectionState(isActive = false)
