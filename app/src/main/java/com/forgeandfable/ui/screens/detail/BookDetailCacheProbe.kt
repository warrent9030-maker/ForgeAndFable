package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.player.DebridCacheAvailability
import com.forgeandfable.domain.player.DebridCacheHints
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Asks the debrid providers which of the magnets on screen they already hold,
 * so ranking can prefer a source that starts now over one that costs a
 * multi-minute provider download.
 *
 * This deliberately runs when the source list lands, not when the user taps
 * Stream. The cache check used to happen inside stream preparation — after the
 * source had already been chosen — which meant the app learned a source was
 * uncached at the one moment that knowledge could no longer be acted on.
 */
internal class BookDetailCacheProbe(
    private val torBoxRepository: TorBoxRepository,
) {
    /**
     * Returns cache answers keyed by `remoteUrl` for the magnets among
     * [candidates]. Providers that were not asked, and lookups that failed, are
     * simply absent: [DebridCacheAvailability] reads a missing answer as
     * unknown, never as uncached.
     */
    suspend fun probe(
        candidates: List<LibraryItemEntity>,
        torBoxEnabled: Boolean,
    ): DebridCacheAvailability {
        if (!torBoxEnabled) return DebridCacheAvailability.EMPTY

        // One entry per distinct magnet. Providers key on the info-hash, so the
        // same torrent offered by three scrapers is a single lookup.
        val byHash = LinkedHashMap<String, MutableList<String>>()
        candidates.asSequence()
            .mapNotNull { candidate -> candidate.remoteUrl?.trim()?.takeIf(String::isNotEmpty) }
            .filter { DebridCacheAvailability.isMagnet(it) }
            .distinct()
            .forEach { url ->
                val hash = TorBoxRepository.extractInfoHash(url)?.lowercase() ?: return@forEach
                byHash.getOrPut(hash) { mutableListOf() }.add(url)
            }
        if (byHash.isEmpty()) return DebridCacheAvailability.EMPTY

        val limited = byHash.entries.take(MAX_HASHES_PER_PROBE)
        val gate = Semaphore(MAX_CONCURRENT_CHECKS)
        val answers = coroutineScope {
            limited.map { (hash, urls) ->
                async {
                    val cached = gate.withPermit { torBoxRepository.checkCached(hash).getOrNull() }
                    // getOrNull() collapses "check failed" into null, which is
                    // what we want: an unreachable provider must not make a
                    // good source look uncached.
                    cached?.let { value -> urls.map { url -> url to DebridCacheHints(torBox = value) } }
                        ?: emptyList()
                }
            }.awaitAll()
        }
        return DebridCacheAvailability.of(answers.flatten().toMap())
    }

    private companion object {
        /**
         * Scrapers routinely return hundreds of hits for one query; checking
         * every magnet would be a burst of requests the user never asked for.
         * The list is already score-ordered, so the cap covers the candidates
         * that could realistically be recommended.
         */
        const val MAX_HASHES_PER_PROBE = 24
        const val MAX_CONCURRENT_CHECKS = 6
    }
}
