package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity

data class DiscoverLandingRows(
    val popular: List<LibraryItemEntity>,
    val newReleases: List<LibraryItemEntity>,
    val highlyRated: List<LibraryItemEntity>,
    val recommended: List<LibraryItemEntity>,
    val moreLikeThis: List<LibraryItemEntity>,
    val continueSeries: List<LibraryItemEntity>,
    val popularTitle: String,
    val highlyRatedTitle: String,
    val recommendedTitle: String?,
    val moreLikeTitle: String?,
    val continueSeriesTitle: String?,
    val searchPlaceholder: String,
)

fun resolveDiscoverLandingRows(
    filter: SearchMediaFilter,
    audiobookPopular: List<LibraryItemEntity>,
    ebookPopular: List<LibraryItemEntity>,
    audiobookNewReleases: List<LibraryItemEntity>,
    ebookNewReleases: List<LibraryItemEntity>,
    audiobookHighlyRated: List<LibraryItemEntity> = emptyList(),
    ebookHighlyRated: List<LibraryItemEntity> = emptyList(),
    recommended: List<LibraryItemEntity> = emptyList(),
    moreLikeThis: List<LibraryItemEntity> = emptyList(),
    continueSeries: List<LibraryItemEntity> = emptyList(),
    personalization: DiscoverPersonalizationPlan = DiscoverPersonalizationPlan(),
): DiscoverLandingRows =
    when (filter) {
        SearchMediaFilter.AUDIOBOOKS -> DiscoverLandingRows(
            popular = audiobookPopular,
            newReleases = audiobookNewReleases,
            highlyRated = audiobookHighlyRated,
            recommended = recommended,
            moreLikeThis = moreLikeThis,
            continueSeries = continueSeries,
            popularTitle = "Popular Audiobooks",
            highlyRatedTitle = "Highly Rated",
            recommendedTitle = personalization.recommendedTitle,
            moreLikeTitle = personalization.moreLikeTitle,
            continueSeriesTitle = personalization.continueSeriesTitle,
            searchPlaceholder = "Search audiobooks…",
        )
        SearchMediaFilter.EBOOKS -> DiscoverLandingRows(
            popular = ebookPopular,
            newReleases = ebookNewReleases,
            highlyRated = ebookHighlyRated,
            recommended = recommended,
            moreLikeThis = moreLikeThis,
            continueSeries = continueSeries,
            popularTitle = "Popular Ebooks",
            highlyRatedTitle = "Highly Rated",
            recommendedTitle = personalization.recommendedTitle,
            moreLikeTitle = personalization.moreLikeTitle,
            continueSeriesTitle = personalization.continueSeriesTitle,
            searchPlaceholder = "Search ebooks…",
        )
    }
