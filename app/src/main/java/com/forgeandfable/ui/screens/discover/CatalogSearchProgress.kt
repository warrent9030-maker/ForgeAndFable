package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity

data class CatalogProviderStatus(
    val name: String,
    val items: List<LibraryItemEntity> = emptyList(),
    val error: String? = null,
    val isLoading: Boolean = false,
)

/**
 * Incremental catalogue-search state for Discover. Each named provider is a
 * slot that can finish on its own; the visible result list is rebuilt from
 * whatever has arrived so far.
 */
object CatalogSearchProgress {
    const val AUDIBLE = "Audible"
    const val GOOGLE_BOOKS = "Google Books"
    const val OPEN_LIBRARY = "Open Library"

    fun start(names: List<String>): List<CatalogProviderStatus> =
        names.map { name -> CatalogProviderStatus(name = name, isLoading = true) }

    fun succeed(
        current: List<CatalogProviderStatus>,
        name: String,
        items: List<LibraryItemEntity>,
    ): List<CatalogProviderStatus> = replace(current, name, items = items, error = null)

    fun fail(
        current: List<CatalogProviderStatus>,
        name: String,
        error: String,
    ): List<CatalogProviderStatus> = replace(current, name, items = emptyList(), error = error)

    fun isSearching(providers: List<CatalogProviderStatus>): Boolean =
        providers.any { it.isLoading }

    fun statusLine(providers: List<CatalogProviderStatus>): String? {
        val loading = providers.filter { it.isLoading }
        if (loading.isEmpty()) return null
        return when (loading.size) {
            1 -> "Searching ${loading.single().name}…"
            else -> {
                val head = loading.dropLast(1).joinToString { it.name }
                "Searching $head and ${loading.last().name}…"
            }
        }
    }

    fun visibleResults(
        query: String,
        filter: SearchMediaFilter,
        providers: List<CatalogProviderStatus>,
    ): List<LibraryItemEntity> {
        return when (filter) {
            SearchMediaFilter.AUDIOBOOKS -> {
                val audible = providers.find { it.name == AUDIBLE } ?: return emptyList()
                if (audible.isLoading) emptyList()
                else rank(query, audible.items)
            }
            SearchMediaFilter.EBOOKS -> {
                val googleBooks = providers.find { it.name == GOOGLE_BOOKS } ?: return emptyList()
                val openLibrary = providers.find { it.name == OPEN_LIBRARY }
                if (googleBooks.isLoading) {
                    emptyList()
                } else {
                    rank(
                        query,
                        DiscoverEbookResultMerger.merge(
                            googleBooks = googleBooks.items,
                            openLibrary = if (openLibrary == null || openLibrary.isLoading) {
                                emptyList()
                            } else {
                                openLibrary.items
                            },
                        ),
                    )
                }
            }
        }
    }

    fun errorMessage(
        filter: SearchMediaFilter,
        providers: List<CatalogProviderStatus>,
    ): String? {
        if (isSearching(providers)) return null
        if (providers.any { it.items.isNotEmpty() }) return null
        val failures = providers.filter { it.error != null }
        if (failures.size == providers.size && providers.isNotEmpty()) {
            return when (filter) {
                SearchMediaFilter.AUDIOBOOKS ->
                    failures.first().error?.let { "Audible search failed: $it" }
                        ?: "Audible search failed."
                SearchMediaFilter.EBOOKS -> "Ebook search failed."
            }
        }
        return "No results found."
    }

    /**
     * The media whose landing feeds should be fetched again because a search
     * just reached that catalogue while its rows were still offline samples.
     * Without this the "Can't reach the catalogue" banner outlived the outage
     * (WAR-47).
     */
    fun feedsToRecover(
        filter: SearchMediaFilter,
        audiobookCatalogueOffline: Boolean,
        ebookCatalogueOffline: Boolean,
    ): SearchMediaFilter? = filter.takeIf {
        when (filter) {
            SearchMediaFilter.AUDIOBOOKS -> audiobookCatalogueOffline
            SearchMediaFilter.EBOOKS -> ebookCatalogueOffline
        }
    }

    private fun replace(
        current: List<CatalogProviderStatus>,
        name: String,
        items: List<LibraryItemEntity>,
        error: String?,
    ): List<CatalogProviderStatus> = current.map { slot ->
        if (slot.name != name) slot
        else slot.copy(items = items, error = error, isLoading = false)
    }

    private fun rank(query: String, items: List<LibraryItemEntity>): List<LibraryItemEntity> =
        DiscoverSearchRanker.rank(query, DiscoverResultDeduper.dedupe(items))
}
