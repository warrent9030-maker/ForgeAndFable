package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.player.DebridCacheAvailability
import com.forgeandfable.domain.player.DebridCacheState

data class SourceRecommendation(
    val source: SourceResult,
    val candidate: LibraryItemEntity,
    val score: Int,
    val confidence: String,
    val summary: String,
    val cacheState: DebridCacheState,
)

/** Chooses one safe default while keeping the raw provider results available as alternatives. */
object SourceRecommendationPolicy {
    fun recommend(
        target: LibraryItemEntity?,
        sources: List<SourceResult>,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
        cacheAvailability: DebridCacheAvailability = DebridCacheAvailability.EMPTY,
    ): SourceRecommendation? {
        if (target == null) return null
        val candidates = rankedCandidates(target, sources, torBoxEnabled, realDebridEnabled, cacheAvailability)
            .filter { (_, item, _) ->
                DownloadSourcePolicy.canStartDownload(
                    item = item,
                    torBoxEnabled = torBoxEnabled,
                    realDebridEnabled = realDebridEnabled,
                )
            }
        val best = candidates.firstOrNull() ?: return null
        val score = best.third
        if (score < MEDIUM_CONFIDENCE_SCORE) return null
        val candidate = best.second
        return SourceRecommendation(
            source = best.first,
            candidate = candidate,
            score = score,
            confidence = SourceTrustMapper.confidenceLabel(score),
            summary = summary(target, candidate, torBoxEnabled, realDebridEnabled, cacheAvailability),
            cacheState = cacheAvailability.stateFor(candidate, torBoxEnabled, realDebridEnabled),
        )
    }

    fun rankedCandidates(
        target: LibraryItemEntity?,
        sources: List<SourceResult>,
        torBoxEnabled: Boolean = false,
        realDebridEnabled: Boolean = false,
        cacheAvailability: DebridCacheAvailability = DebridCacheAvailability.EMPTY,
    ): List<Triple<SourceResult, LibraryItemEntity, Int>> {
        if (target == null) return emptyList()
        return sources
            // A title-only recovery is useful for manual inspection, but it
            // lacks edition/author evidence and must never become an automatic
            // stream or download choice.
            .filterNot { it.usedFallback }
            .flatMap { source ->
                SourceTrustMapper.collapseDuplicates(source.items).map { source to it }
            }
            .filter { (_, item) -> item.mediaType == target.mediaType }
            .filter { (_, item) -> !isClearlyDifferentWork(target, item) }
            .map { (source, item) ->
                Triple(
                    source,
                    item,
                    SourceTrustMapper.score(
                        target = target,
                        candidate = item,
                        torBoxEnabled = torBoxEnabled,
                        realDebridEnabled = realDebridEnabled,
                        cacheAvailability = cacheAvailability,
                    ),
                )
            }
            .filter { it.third >= MEDIUM_CONFIDENCE_SCORE }
            // Cache state sorts ahead of score, not as a bonus folded into it.
            // An uncached magnet is not a slightly worse match, it is the same
            // match after several minutes of provider download — and that cost
            // is identical whether the user goes on to stream or to download.
            // A score bonus large enough to express that would swamp title
            // matching outright, so the two are kept as separate keys.
            .sortedWith(
                compareBy<Triple<SourceResult, LibraryItemEntity, Int>> {
                    cacheAvailability.stateFor(it.second, torBoxEnabled, realDebridEnabled).waitRank
                }
                    .thenByDescending { it.third }
                    .thenBy { it.first.scraperName.lowercase() }
                    .thenBy { it.second.title.lowercase() },
            )
    }

    private fun isClearlyDifferentWork(target: LibraryItemEntity, candidate: LibraryItemEntity): Boolean {
        val title = target.title.normalizedWorkText()
        val candidateTitle = candidate.title.normalizedWorkText()
        if (title.isBlank()) return false
        val author = target.author.normalizedWorkText()
        val authorMatches = author.isBlank() || candidate.author.normalizedWorkText() == author ||
            candidate.author.normalizedWorkText().contains(author)
        if (candidateTitle == title) return !authorMatches
        // A shared token is insufficient evidence: sequel/biography titles such
        // as “Dreamer of Dune” otherwise outrank the requested work. Allow only
        // suffixes that describe an edition or recording, never another work.
        if (!candidateTitle.startsWith("$title ") || !authorMatches) return true
        val suffix = candidateTitle.removePrefix("$title ").trim()
        if (author.isNotBlank() && suffix == author) return false
        return ALLOWED_EDITION_SUFFIXES.none { suffix == it || suffix.startsWith("$it ") }
    }

    private fun String.normalizedWorkText(): String = lowercase()
        .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
        .trim()
        .replace(Regex("\\s+"), " ")

    private val ALLOWED_EDITION_SUFFIXES = setOf(
        "audiobook", "audio", "full cast", "fullcast", "unabridged",
        "abridged", "narrated", "edition", "release", "remaster",
    )

    private fun summary(
        target: LibraryItemEntity,
        candidate: LibraryItemEntity,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
        cacheAvailability: DebridCacheAvailability,
    ): String {
        val cacheState = cacheAvailability.stateFor(candidate, torBoxEnabled, realDebridEnabled)
        val reasons = buildList {
            if (target.title.equals(candidate.title, ignoreCase = true)) add("exact title")
            if (target.author.isNotBlank() && target.author.equals(candidate.author, ignoreCase = true)) {
                add("matching author")
            }
            if (candidate.format.name != "UNKNOWN") add(candidate.format.name)
            if (candidate.fileSize > 0L) add("file size available")
            candidate.sourceQuality?.displayLabel()?.let(::add)
            // "Not cached" is stated, not filtered out. Hiding it was why an
            // uncached pick looked identical to an instant one right up until
            // the user tapped it and waited.
            cacheState.label?.let(::add)
        }
        return reasons.ifEmpty { listOf("best available title match") }
            .joinToString(" • ")
            .replaceFirstChar { it.uppercase() }
    }

    private const val MEDIUM_CONFIDENCE_SCORE = 80
}
