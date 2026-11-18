package com.forgeandfable.domain.search

/**
 * Timing shared by the two search-as-you-type entry points: the library screen's
 * search field and the search screen.
 *
 * The bounded library query runs in about a millisecond, so this delay is now
 * most of what a reader waits for between the last keystroke and results. It
 * stays long enough that typing at speed does not run a query per character.
 */
object LibrarySearchTiming {
    const val DEBOUNCE_MS = 120L
}
