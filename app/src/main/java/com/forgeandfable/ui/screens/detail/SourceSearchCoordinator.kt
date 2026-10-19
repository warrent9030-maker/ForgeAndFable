package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.scraper.ScraperEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

/** Bounded, cancellation-aware search policy for one configured source. */
class SourceSearchCoordinator(
    private val engine: ScraperEngine,
    /** Two sequential source requests need one shared budget; 30s covers slow APIs. */
    private val deadlineMs: Long = 30_000L,
) {
    data class Outcome(val items: List<LibraryItemEntity>, val usedFallback: Boolean)

    suspend fun search(
        config: ScraperConfigEntity,
        title: String,
        author: String,
        mediaType: MediaType,
        queryOverride: String? = null,
    ): Result<Outcome>? = withTimeoutOrNull(deadlineMs) {
        val exactQuery = queryOverride?.trim()?.takeIf { it.isNotEmpty() } ?: listOf(title.trim(), author.trim().takeIf { it.isNotEmpty() })
            .filterNotNull()
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        val titleQuery = title.trim()
        val exact = engine.search(config, exactQuery, maxPages = 1)
        exact.exceptionOrNull()?.let { error ->
            if (error is CancellationException) throw error
            return@withTimeoutOrNull Result.failure(error)
        }
        val exactItems = exact.getOrThrow()
        if (exactItems.any { it.mediaType == mediaType && it.hasUsableLink() }) {
            return@withTimeoutOrNull Result.success(Outcome(exactItems, usedFallback = false))
        }
        if (titleQuery.isMeaningful() && titleQuery.normalizedSearchText() != exactQuery.normalizedSearchText()) {
            val broader = engine.search(config, titleQuery, maxPages = 1)
            broader.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
                return@withTimeoutOrNull Result.failure(error)
            }
            return@withTimeoutOrNull Result.success(Outcome(broader.getOrThrow(), usedFallback = true))
        }
        Result.success(Outcome(exactItems, usedFallback = false))
    }

    private fun LibraryItemEntity.hasUsableLink(): Boolean =
        !remoteUrl.isNullOrBlank() ||
            torBoxTorrentId != null ||
            !realDebridTorrentId.isNullOrBlank()

    private fun String.isMeaningful(): Boolean = normalizedSearchText().length >= 2
}
