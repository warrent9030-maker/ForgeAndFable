package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.LinkedHashMap
import java.util.Locale

/** A cover found for a source item, ready to be applied to the source list. */
internal data class CoverArtUpdate(
    val scraperName: String,
    val sourceItem: LibraryItemEntity,
    val coverUrl: String,
)

/**
 * Bounded, shared cover lookups for the detail source list.
 *
 * The cache belongs to the ViewModel lifetime and stores only stable image URLs.
 * Query-string URLs are deliberately kept in the in-flight result only because
 * provider signed media URLs must never be retained in a cache.
 */
internal class CoverArtEnricher(
    private val lookup: suspend (title: String, author: String, region: String) -> Result<List<LibraryItemEntity>>,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val maxCandidates: Int = MAX_CANDIDATES,
    private val maxConcurrency: Int = MAX_CONCURRENCY,
    private val cacheTtlMillis: Long = CACHE_TTL_MILLIS,
    private val cacheCapacity: Int = CACHE_CAPACITY,
) {
    private data class Key(val title: String, val author: String, val region: String)
    private data class Cached(val coverUrl: String?, val expiresAt: Long)

    private val cache = LinkedHashMap<Key, Cached>(cacheCapacity, 0.75f, true)
    private val gate = Semaphore(maxConcurrency.coerceAtLeast(1))
    private val inFlight = mutableMapOf<Key, kotlinx.coroutines.Deferred<String?>>()

    /** Runs at most one lookup per distinct query and emits updates in batches. */
    suspend fun enrich(
        sourceResults: List<SourceResult>,
        isCurrent: () -> Boolean = { true },
        priority: (LibraryItemEntity) -> Int = { 0 },
        onBatch: suspend (List<CoverArtUpdate>) -> Unit,
    ) {
        val candidates = sourceResults.asSequence()
            .flatMap { result -> result.items.asSequence().filter { it.coverUrl.isNullOrBlank() }.map { result.scraperName to it } }
            .sortedByDescending { priority(it.second) }
            .take(maxCandidates)
            .toList()
        if (candidates.isEmpty() || !isCurrent()) return

        val grouped = candidates.groupBy { (_, item) -> keyFor(item) }
        coroutineScope {
            val updates = Channel<List<CoverArtUpdate>>(Channel.UNLIMITED)
            val jobs = grouped.map { (key, groupedItems) ->
                async {
                    var completed = emptyList<CoverArtUpdate>()
                    try {
                        val cover = sharedLookup(key)
                        if (cover != null && isCurrent()) {
                            completed = groupedItems.map { (scraper, item) -> CoverArtUpdate(scraper, item, cover) }
                        }
                    } finally {
                        // Even a cancelled shared lookup must release the collector.
                        updates.trySend(completed)
                    }
                }
            }
            var received = 0
            while (received < jobs.size) {
                val completed = updates.receive().toMutableList()
                received++
                while (received < jobs.size && completed.size < UPDATE_BATCH_SIZE) {
                    val next = updates.tryReceive().getOrNull() ?: break
                    completed += next
                    received++
                }
                if (isCurrent()) completed.chunked(UPDATE_BATCH_SIZE).forEach { onBatch(it) }
            }
            jobs.awaitAll()
        }
    }

    private suspend fun CoroutineScope.sharedLookup(key: Key, retryOwnerCancellation: Boolean = true): String? {
        val deferred = synchronized(inFlight) {
            inFlight[key] ?: async { gate.withPermit { lookupCoverUncached(key) } }.also { created ->
                inFlight[key] = created
                created.invokeOnCompletion {
                    synchronized(inFlight) { if (inFlight[key] === created) inFlight.remove(key) }
                }
            }
        }
        return try {
            deferred.await()
        } catch (cancelled: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (!retryOwnerCancellation) throw cancelled
            // The lookup's original caller may have been superseded while a
            // second live search was sharing it. Retry under the live caller.
            synchronized(inFlight) { if (inFlight[key] === deferred) inFlight.remove(key) }
            sharedLookup(key, retryOwnerCancellation = false)
        }
    }

    private suspend fun lookupCoverUncached(key: Key): String? {
        val now = nowMillis()
        synchronized(cache) {
            cache[key]?.takeIf { it.expiresAt > now }?.let { return it.coverUrl }
            cache.remove(key)
        }
        val result = lookup(key.title, key.author, key.region)
        result.exceptionOrNull()?.let { error ->
            if (error is CancellationException) throw error
            return null
        }
        val cover = result.getOrNull()
            ?.asSequence()
            ?.mapNotNull { it.coverUrl?.trim()?.takeIf(String::isNotEmpty) }
            ?.firstOrNull()
        // Signed URLs (or any URL carrying a query/fragment) are transient.
        if (cover == null || ('?' !in cover && '#' !in cover)) {
            synchronized(cache) {
                cache[key] = Cached(cover, now + cacheTtlMillis)
                while (cache.size > cacheCapacity) cache.entries.iterator().next().also { cache.remove(it.key) }
            }
        }
        return cover
    }

    private fun keyFor(item: LibraryItemEntity) = Key(
        title = normalize(item.title),
        author = normalize(item.author),
        region = DEFAULT_REGION,
    )

    private fun normalize(value: String): String = value.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")

    private companion object {
        const val MAX_CANDIDATES = 24
        const val MAX_CONCURRENCY = 4
        const val UPDATE_BATCH_SIZE = 8
        const val CACHE_CAPACITY = 64
        const val CACHE_TTL_MILLIS = 15 * 60 * 1000L
        const val DEFAULT_REGION = "us"
    }
}
