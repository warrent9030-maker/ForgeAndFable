package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity

data class DiscoverLandingRows(
    val popular: List<LibraryItemEntity>,
    val newReleases: List<LibraryItemEntity>,
    val popularTitle: String,
    val searchPlaceholder: String,
)

fun resolveDiscoverLandingRows(
    filter: SearchMediaFilter,
    audiobookPopular: List<LibraryItemEntity>,
    ebookPopular: List<LibraryItemEntity>,
    audiobookNewReleases: List<LibraryItemEntity>,
    ebookNewReleases: List<LibraryItemEntity>,
): DiscoverLandingRows =
    when (filter) {
        SearchMediaFilter.AUDIOBOOKS -> DiscoverLandingRows(
            popular = audiobookPopular,
            newReleases = audiobookNewReleases,
            popularTitle = "Popular Audiobooks",
            searchPlaceholder = "Search audiobooks…",
        )
        SearchMediaFilter.EBOOKS -> DiscoverLandingRows(
            popular = ebookPopular,
            newReleases = ebookNewReleases,
            popularTitle = "Popular Ebooks",
            searchPlaceholder = "Search ebooks…",
        )
    }
