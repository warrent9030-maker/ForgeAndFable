package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.dao.LibraryWithProgress

data class LibrarySeriesShelf(
    val name: String,
    val items: List<LibraryWithProgress>,
)

sealed class LibraryDisplayEntry {
    data class Book(val item: LibraryWithProgress) : LibraryDisplayEntry()
    data class Series(val shelf: LibrarySeriesShelf) : LibraryDisplayEntry()
}

object LibrarySeriesMapper {

    fun shelvesFor(items: List<LibraryWithProgress>): List<LibrarySeriesShelf> =
        items
            .mapNotNull { item ->
                val explicitSeriesName = item.item.seriesName.trim()
                if (explicitSeriesName.isNotBlank()) {
                    SeriesItem(explicitSeriesName, item, inferredSeriesNumber = null)
                } else {
                    val inferredSeries = inferSeriesFromTitle(item.item.title) ?: return@mapNotNull null
                    SeriesItem(inferredSeries.name, item, inferredSeries.number)
                }
            }
            .groupBy(
                keySelector = { it.seriesName },
            )
            .map { (seriesName, seriesItems) ->
                LibrarySeriesShelf(
                    name = seriesName,
                    items = seriesItems.sortedWith(seriesItemComparator).map { it.item },
                )
            }
            .sortedWith(
                compareBy<LibrarySeriesShelf> { it.name.lowercase() }
                    .thenBy { it.name },
            )

    fun libraryEntriesFor(items: List<LibraryWithProgress>): List<LibraryDisplayEntry> {
        val originalPositions = items
            .mapIndexed { index, item -> item.item.id to index }
            .toMap()
        val groupedShelves = shelvesFor(items).filter { it.items.size >= 2 }
        val groupedItemIds = groupedShelves
            .flatMap { shelf -> shelf.items.map { it.item.id } }
            .toSet()

        val bookEntries = items
            .filterNot { it.item.id in groupedItemIds }
            .map { item ->
                PositionedEntry(
                    position = originalPositions[item.item.id] ?: Int.MAX_VALUE,
                    entry = LibraryDisplayEntry.Book(item),
                )
            }
        val seriesEntries = groupedShelves.map { shelf ->
            PositionedEntry(
                position = shelf.items.minOf { originalPositions[it.item.id] ?: Int.MAX_VALUE },
                entry = LibraryDisplayEntry.Series(shelf),
            )
        }

        return (bookEntries + seriesEntries)
            .sortedBy { it.position }
            .map { it.entry }
    }

    private val seriesItemComparator = compareBy<SeriesItem>(
        { it.item.item.seriesNumber ?: it.inferredSeriesNumber ?: Double.MAX_VALUE },
        { it.item.item.title.lowercase() },
        { it.item.item.title },
    )

    private fun inferSeriesFromTitle(title: String): InferredSeries? {
        val normalizedTitle = title
            .lowercase()
            .replace(nonAlphanumeric, " ")
            .trim()

        val bookNumber = harryPotterTitlePrefixes.firstNotNullOfOrNull { (prefix, number) ->
            number.takeIf { normalizedTitle.startsWith(prefix) }
        }

        return bookNumber?.let { InferredSeries(name = "Harry Potter", number = it) }
    }

    private data class SeriesItem(
        val seriesName: String,
        val item: LibraryWithProgress,
        val inferredSeriesNumber: Double?,
    )

    private data class InferredSeries(
        val name: String,
        val number: Double,
    )

    private data class PositionedEntry(
        val position: Int,
        val entry: LibraryDisplayEntry,
    )

    /** Compiled once: this ran once per library item per emission before. */
    private val nonAlphanumeric = Regex("[^a-z0-9]+")

    private val harryPotterTitlePrefixes = listOf(
        "harry potter and the philosopher s stone" to 1.0,
        "harry potter and the philosophers stone" to 1.0,
        "harry potter and the sorcerer s stone" to 1.0,
        "harry potter and the sorcerers stone" to 1.0,
        "harry potter and the chamber of secrets" to 2.0,
        "harry potter and the prisoner of azkaban" to 3.0,
        "harry potter and the goblet of fire" to 4.0,
        "harry potter and the order of the phoenix" to 5.0,
        "harry potter and the half blood prince" to 6.0,
        "harry potter and the deathly hallows" to 7.0,
    )
}
