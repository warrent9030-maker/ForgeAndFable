package com.forgeandfable.ui.screens.discover

data class DiscoverPersonalizationPlan(
    val recommendedGenre: String? = null,
    val recommendedTitle: String? = null,
    val moreLikeAuthor: String? = null,
    val moreLikeTitle: String? = null,
    val continueSeriesName: String? = null,
    val continueSeriesTitle: String? = null,
) {
    val hasPersonalization: Boolean
        get() = recommendedGenre != null || moreLikeAuthor != null || continueSeriesName != null
}

fun resolveDiscoverPersonalization(
    profile: DiscoverTasteProfile,
): DiscoverPersonalizationPlan {
    val genre = profile.topGenres.firstOrNull()
    val author = profile.topAuthors.firstOrNull()
    val series = profile.seriesInProgress.firstOrNull()?.seriesName

    return DiscoverPersonalizationPlan(
        recommendedGenre = genre,
        recommendedTitle = genre?.let { "Because you like $it" },
        moreLikeAuthor = author,
        moreLikeTitle = author?.let { "More from $it" },
        continueSeriesName = series,
        continueSeriesTitle = series?.let { "Continue $it" },
    )
}

/**
 * Exclude items already present in the user's library (by source+sourceId, then title+author).
 */
fun excludeLibraryOwned(
    candidates: List<com.forgeandfable.data.local.entity.LibraryItemEntity>,
    libraryItems: List<com.forgeandfable.data.local.entity.LibraryItemEntity>,
): List<com.forgeandfable.data.local.entity.LibraryItemEntity> {
    if (candidates.isEmpty() || libraryItems.isEmpty()) return candidates
    val ownedKeys = libraryItems.mapTo(mutableSetOf()) { ownershipKey(it) }
    val ownedTitles = libraryItems.mapTo(mutableSetOf()) {
        normalizeTitleAuthor(it.title, it.author)
    }
    return candidates.filterNot { candidate ->
        ownershipKey(candidate) in ownedKeys ||
            normalizeTitleAuthor(candidate.title, candidate.author) in ownedTitles
    }
}

private fun ownershipKey(item: com.forgeandfable.data.local.entity.LibraryItemEntity): String =
    "${item.source.name}|${item.sourceId.trim().lowercase()}"

private fun normalizeTitleAuthor(title: String, author: String): String =
    "${title.trim().lowercase()}|${author.trim().lowercase()}"
