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
        val editedQuery = queryOverride?.trim()?.takeIf { it.isNotEmpty() }
        val titleQuery = title.trim()
        val exactQuery = editedQuery ?: listOf(titleQuery, author.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
        // `{TITLE}` sources get the bare book title, or the user's edited query as typed.
        val exactTitle = if (editedQuery == null) titleQuery.takeIf { it.isNotEmpty() } else null
        val exact = engine.search(config, exactQuery, title = exactTitle, author = author, maxPages = 1)
        exact.exceptionOrNull()?.let { error ->
            if (error is CancellationException) throw error
            return@withTimeoutOrNull Result.failure(error)
        }
        val exactItems = exact.getOrThrow()
        if (exactItems.any { it.mediaType == mediaType && it.hasUsableLink() }) {
            return@withTimeoutOrNull Result.success(Outcome(exactItems, usedFallback = false))
        }
        if (titleQuery.isMeaningful() && fallbackDiffers(config, exactQuery, exactTitle ?: exactQuery, titleQuery)) {
            val broader = engine.search(config, titleQuery, title = titleQuery, author = author, maxPages = 1)
            broader.exceptionOrNull()?.let { error ->
                if (error is CancellationException) throw error
                return@withTimeoutOrNull Result.failure(error)
            }
            return@withTimeoutOrNull Result.success(Outcome(broader.getOrThrow(), usedFallback = true))
        }
        Result.success(Outcome(exactItems, usedFallback = false))
    }

    /**
     * The title-only retry is worth a request only when it would send something
     * new: different free text to a `{query}` source, or a different `{TITLE}`.
     * A title-and-author source such as the builder presets already got the bare
     * title on the first request.
     */
    private fun fallbackDiffers(
        config: ScraperConfigEntity,
        exactQuery: String,
        exactTitle: String,
        titleQuery: String,
    ): Boolean {
        val title = titleQuery.normalizedSearchText()
        val queryDiffers = exactQuery.normalizedSearchText() != title && engine.searchUsesQueryText(config)
        return queryDiffers || exactTitle.normalizedSearchText() != title
    }

    private fun LibraryItemEntity.hasUsableLink(): Boolean =
        !remoteUrl.isNullOrBlank() ||
            torBoxTorrentId != null ||
            !realDebridTorrentId.isNullOrBlank()

    private fun String.isMeaningful(): Boolean = normalizedSearchText().length >= 2
}
