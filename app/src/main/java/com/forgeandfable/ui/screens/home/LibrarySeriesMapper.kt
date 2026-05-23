package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.dao.LibraryWithProgress

data class LibrarySeriesShelf(
    val name: String,
    val items: List<LibraryWithProgress>,
)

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

    private val seriesItemComparator = compareBy<SeriesItem>(
        { it.item.item.seriesNumber ?: it.inferredSeriesNumber ?: Double.MAX_VALUE },
        { it.item.item.title.lowercase() },
        { it.item.item.title },
    )

    private fun inferSeriesFromTitle(title: String): InferredSeries? {
        val normalizedTitle = title
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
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
