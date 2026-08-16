package com.forgeandfable.ui.screens.detail

/**
 * Incremental source-search state. Book detail keeps one [SourceResult] row per
 * scraper and fills it in as that provider finishes, instead of waiting for the
 * slowest request before showing anything.
 */
object SourceSearchProgress {
    fun placeholders(scraperNames: List<String>): List<SourceResult> =
        scraperNames.map { name ->
            SourceResult(scraperName = name, items = emptyList(), isLoading = true)
        }

    fun complete(
        current: List<SourceResult>,
        completed: SourceResult,
    ): List<SourceResult> {
        if (current.none { it.scraperName == completed.scraperName }) return current
        return current.map { existing ->
            if (existing.scraperName != completed.scraperName) {
                existing
            } else {
                completed.copy(isLoading = false)
            }
        }
    }

    fun isSearching(results: List<SourceResult>): Boolean = results.any { it.isLoading }

    fun statusLine(results: List<SourceResult>): String? {
        val pending = results.count { it.isLoading }
        if (pending <= 0) return null
        return if (pending == results.size) {
            "Searching $pending source${if (pending == 1) "" else "s"}…"
        } else {
            "Searching $pending more source${if (pending == 1) "" else "s"}…"
        }
    }

    /**
     * Keep a finished empty provider visible so the user can see it returned
     * nothing. Hide a provider whose only hits were already shown as the
     * recommended source.
     */
    fun shouldShowCard(source: SourceResult, visibleItemCount: Int): Boolean {
        if (source.isLoading || source.error != null || visibleItemCount > 0) return true
        return source.items.isEmpty()
    }
}
