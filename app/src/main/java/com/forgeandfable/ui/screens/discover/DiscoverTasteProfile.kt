package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity

data class DiscoverSeriesHint(
    val seriesName: String,
    val highestOwnedNumber: Double?,
)

data class DiscoverTasteProfile(
    val topGenres: List<String> = emptyList(),
    val topAuthors: List<String> = emptyList(),
    val seriesInProgress: List<DiscoverSeriesHint> = emptyList(),
) {
    val isEmpty: Boolean
        get() = topGenres.isEmpty() && topAuthors.isEmpty() && seriesInProgress.isEmpty()
}

/**
 * Builds a lightweight taste profile from library + recently viewed items.
 * Genres/authors are frequency-ranked; series keep the highest owned number.
 */
fun buildDiscoverTasteProfile(
    libraryItems: List<LibraryItemEntity>,
    recentlyViewed: List<LibraryItemEntity> = emptyList(),
    maxGenres: Int = 5,
    maxAuthors: Int = 5,
    maxSeries: Int = 3,
): DiscoverTasteProfile {
    val combined = libraryItems + recentlyViewed

    val genreCounts = linkedMapOf<String, Int>()
    val authorCounts = linkedMapOf<String, Int>()
    val seriesHighest = linkedMapOf<String, Double?>()

    combined.forEach { item ->
        splitCsvTokens(item.genres).forEach { genre ->
            genreCounts[genre] = (genreCounts[genre] ?: 0) + 1
        }
        splitPeople(item.author).forEach { author ->
            authorCounts[author] = (authorCounts[author] ?: 0) + 1
        }
        val series = item.seriesName.trim()
        if (series.isNotEmpty()) {
            val current = seriesHighest[series]
            val next = item.seriesNumber
            seriesHighest[series] = when {
                current == null -> next
                next == null -> current
                else -> maxOf(current, next)
            }
        }
    }

    val topGenres = genreCounts.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
        .map { it.key }
        .take(maxGenres)

    val topAuthors = authorCounts.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.lowercase() })
        .map { it.key }
        .take(maxAuthors)

    val seriesInProgress = seriesHighest.entries
        .sortedBy { it.key.lowercase() }
        .map { DiscoverSeriesHint(seriesName = it.key, highestOwnedNumber = it.value) }
        .take(maxSeries)

    return DiscoverTasteProfile(
        topGenres = topGenres,
        topAuthors = topAuthors,
        seriesInProgress = seriesInProgress,
    )
}

private fun splitCsvTokens(value: String): List<String> =
    value.split(',')
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }

private fun splitPeople(value: String): List<String> =
    value.split(',', ';', '&')
        .map { it.trim() }
        .filter { it.isNotBlank() && !it.equals("Unknown Author", ignoreCase = true) }
        .distinctBy { it.lowercase() }
