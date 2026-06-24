package com.forgeandfable.domain.export

import com.forgeandfable.ui.screens.home.LibraryDisplayEntry

/**
 * Pure logic for building a bulk Kindle export request from the current
 * library selection.  Testable without Android framework dependencies.
 */
object KindleExportRequestBuilder {

    data class ExportRequest(
        val itemIds: List<Long>,
        val email: String,
    )

    /**
     * Gathers all selected item IDs (explicit books + all items inside selected series).
     *
     * @param selectedItemIds IDs of individually selected books.
     * @param selectedSeriesNames Names of selected series shelves.
     * @param libraryEntries Full list of library display entries (used to expand series).
     * @param email Destination Kindle email.
     * @return A non-empty [ExportRequest] if the selection and email are valid, or null.
     */
    fun build(
        selectedItemIds: Set<Long>,
        selectedSeriesNames: Set<String>,
        libraryEntries: List<LibraryDisplayEntry>,
        email: String,
        includeSeriesItems: Boolean = true,
    ): ExportRequest? {
        val seriesItems = if (includeSeriesItems) {
            libraryEntries
                .filterIsInstance<LibraryDisplayEntry.Series>()
                .filter { it.shelf.name in selectedSeriesNames }
                .flatMap { series -> series.shelf.items.map { it.item.id } }
        } else {
            emptyList()
        }
        val allIds = (selectedItemIds + seriesItems).distinct()

        if (allIds.isEmpty() || !KindleEmailValidator.isValid(email)) {
            return null
        }
        return ExportRequest(itemIds = allIds, email = email)
    }
}
