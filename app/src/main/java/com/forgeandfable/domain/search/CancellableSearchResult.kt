package com.forgeandfable.domain.search

import kotlin.coroutines.cancellation.CancellationException

/**
 * Repository and scraper calls wrap work in `runCatching`, which turns a
 * cancelled coroutine into `Result.failure`. Re-throw so callers stop instead
 * of publishing that cancellation as a user-facing search error.
 */
fun Result<*>.rethrowIfCancelled() {
    val error = exceptionOrNull() ?: return
    if (error is CancellationException) throw error
}

fun isCurrentSearch(startedGeneration: Long, currentGeneration: Long): Boolean =
    startedGeneration == currentGeneration
