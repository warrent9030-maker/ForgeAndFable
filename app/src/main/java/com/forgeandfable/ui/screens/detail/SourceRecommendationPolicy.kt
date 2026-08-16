package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.player.DebridCacheHints

data class SourceRecommendation(
    val source: SourceResult,
    val candidate: LibraryItemEntity,
    val score: Int,
    val confidence: String,
    val summary: String,
)

/** Chooses one safe default while keeping the raw provider results available as alternatives. */
object SourceRecommendationPolicy {
    fun recommend(
        target: LibraryItemEntity?,
        sources: List<SourceResult>,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
    ): SourceRecommendation? {
        if (target == null) return null
        val candidates = rankedCandidates(target, sources, torBoxEnabled, realDebridEnabled)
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
            summary = summary(target, candidate, torBoxEnabled, realDebridEnabled),
        )
    }

    fun rankedCandidates(
        target: LibraryItemEntity?,
        sources: List<SourceResult>,
        torBoxEnabled: Boolean = false,
        realDebridEnabled: Boolean = false,
    ): List<Triple<SourceResult, LibraryItemEntity, Int>> {
        if (target == null) return emptyList()
        return sources
            .flatMap { source ->
                SourceTrustMapper.collapseDuplicates(source.items).map { source to it }
            }
            .filter { (_, item) -> item.mediaType == target.mediaType }
            .map { (source, item) ->
                Triple(
                    source,
                    item,
                    SourceTrustMapper.score(
                        target = target,
                        candidate = item,
                        torBoxEnabled = torBoxEnabled,
                        realDebridEnabled = realDebridEnabled,
                    ),
                )
            }
            .filter { it.third >= MEDIUM_CONFIDENCE_SCORE }
            .sortedWith(
                compareByDescending<Triple<SourceResult, LibraryItemEntity, Int>> { it.third }
                    .thenBy { it.first.scraperName.lowercase() }
                    .thenBy { it.second.title.lowercase() },
            )
    }

    private fun summary(
        target: LibraryItemEntity,
        candidate: LibraryItemEntity,
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
    ): String {
        val hints = DebridCacheHints.fromDescription(candidate.description)
        val reasons = buildList {
            if (target.title.equals(candidate.title, ignoreCase = true)) add("exact title")
            if (target.author.isNotBlank() && target.author.equals(candidate.author, ignoreCase = true)) {
                add("matching author")
            }
            if (candidate.format.name != "UNKNOWN") add(candidate.format.name)
            if (candidate.fileSize > 0L) add("file size available")
            candidate.sourceQuality?.displayLabel()?.let(::add)
            hints.labels()
                .filter { it != DebridCacheHints.NOT_CACHED_LABEL }
                .filter { label ->
                    when (label) {
                        DebridCacheHints.TORBOX_CACHED_LABEL -> torBoxEnabled
                        DebridCacheHints.REAL_DEBRID_CACHED_LABEL -> realDebridEnabled
                        DebridCacheHints.CACHED_LABEL -> torBoxEnabled || realDebridEnabled
                        else -> true
                    }
                }
                .forEach(::add)
        }
        return reasons.ifEmpty { listOf("best available title match") }
            .joinToString(" • ")
            .replaceFirstChar { it.uppercase() }
    }

    private const val MEDIUM_CONFIDENCE_SCORE = 80
}
