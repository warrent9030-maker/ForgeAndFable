package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.dao.LibraryWithProgress

data class LibrarySeriesShelf(
    val name: String,
    val items: List<LibraryWithProgress>,
)

object LibrarySeriesMapper {

    fun shelvesFor(items: List<LibraryWithProgress>): List<LibrarySeriesShelf> =
        items
            .filter { it.item.seriesName.isNotBlank() }
            .groupBy { it.item.seriesName.trim() }
            .map { (seriesName, seriesItems) ->
                LibrarySeriesShelf(
                    name = seriesName,
                    items = seriesItems.sortedWith(seriesItemComparator),
                )
            }
            .sortedWith(
                compareBy<LibrarySeriesShelf> { it.name.lowercase() }
                    .thenBy { it.name },
            )

    private val seriesItemComparator = compareBy<LibraryWithProgress>(
        { it.item.seriesNumber ?: Double.MAX_VALUE },
        { it.item.title.lowercase() },
        { it.item.title },
    )
}
