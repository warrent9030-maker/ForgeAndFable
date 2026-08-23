package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity

/**
 * How long a source makes the user wait before anything can start.
 *
 * An uncached magnet costs the same wait whether the user taps Stream or
 * Download: both ask the debrid provider to pull the torrent into its own
 * cache first, and only then does playback or the device transfer begin. So
 * this is a property of the *source*, not of the action taken on it, and it
 * ranks and labels the same way for both.
 */
enum class DebridCacheState {
    /** Provider already holds this torrent; playback starts in seconds. */
    CACHED,

    /** Not a magnet: no provider caching step stands between the user and the file. */
    NOT_APPLICABLE,

    /** Nothing reported on it. Might be instant, might be several minutes. */
    UNKNOWN,

    /** Provider does not hold it, and must fetch the whole torrent before anything starts. */
    NOT_CACHED,
    ;

    /**
     * Sort key for "how soon can this start", lowest first.
     *
     * [CACHED] and [NOT_APPLICABLE] tie: neither waits on a provider. [UNKNOWN]
     * sorts ahead of [NOT_CACHED] because an unknown source may turn out to be
     * instant, while a known-uncached one definitely is not.
     */
    val waitRank: Int
        get() = when (this) {
            CACHED, NOT_APPLICABLE -> 0
            UNKNOWN -> 1
            NOT_CACHED -> 2
        }

    /** Row label, or null where there is nothing useful to say. */
    val label: String?
        get() = when (this) {
            CACHED -> "Cached — starts now"
            NOT_CACHED -> "Not cached — may take several minutes"
            UNKNOWN -> "Cache status unknown"
            NOT_APPLICABLE -> null
        }
}

/**
 * Live cache answers from the debrid providers, keyed by the candidate's
 * `remoteUrl`, layered over the weaker hints a scraper may have written into an
 * item description.
 *
 * Keyed by URL rather than info-hash so nothing outside the probe needs to know
 * how a hash is extracted from a magnet. A provider that was never asked, or
 * whose check failed, is absent — which reads as [DebridCacheState.UNKNOWN] and
 * never as "not cached". Guessing "not cached" on a failed lookup would bury a
 * perfectly good source.
 */
data class DebridCacheAvailability(
    private val byRemoteUrl: Map<String, DebridCacheHints> = emptyMap(),
) {
    fun hintsFor(item: LibraryItemEntity): DebridCacheHints {
        val fromDescription = DebridCacheHints.fromDescription(item.description)
        val live = item.remoteUrl?.let { byRemoteUrl[it.trim()] } ?: return fromDescription
        // A live answer outranks the description, per provider. Where the probe
        // stayed silent about one provider, the description still speaks for it.
        return DebridCacheHints(
            torBox = live.torBox ?: fromDescription.torBox,
            realDebrid = live.realDebrid ?: fromDescription.realDebrid,
        )
    }

    fun stateFor(
        item: LibraryItemEntity,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
    ): DebridCacheState {
        if (!isMagnet(item.remoteUrl)) return DebridCacheState.NOT_APPLICABLE
        val hints = hintsFor(item)
        val answers = buildList {
            if (torBoxEnabled) add(hints.torBox)
            if (realDebridEnabled) add(hints.realDebrid)
        }
        return when {
            answers.isEmpty() -> DebridCacheState.UNKNOWN
            answers.any { it == true } -> DebridCacheState.CACHED
            // Only call it uncached once every enabled provider actually answered.
            answers.all { it == false } -> DebridCacheState.NOT_CACHED
            else -> DebridCacheState.UNKNOWN
        }
    }

    operator fun plus(other: DebridCacheAvailability): DebridCacheAvailability =
        DebridCacheAvailability(byRemoteUrl + other.byRemoteUrl)

    companion object {
        val EMPTY = DebridCacheAvailability()

        fun of(entries: Map<String, DebridCacheHints>): DebridCacheAvailability =
            DebridCacheAvailability(entries.mapKeys { (url, _) -> url.trim() })

        fun isMagnet(remoteUrl: String?): Boolean =
            remoteUrl?.trim()?.startsWith("magnet:", ignoreCase = true) == true
    }
}
