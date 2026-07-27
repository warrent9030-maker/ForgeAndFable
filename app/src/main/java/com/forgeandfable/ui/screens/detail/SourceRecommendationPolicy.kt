package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity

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
        val candidates = sources
            .flatMap { source ->
                SourceTrustMapper.collapseDuplicates(source.items).map { source to it }
            }
            .filter { (_, item) -> item.mediaType == target.mediaType }
            .filter { (_, item) ->
                DownloadSourcePolicy.canStartDownload(
                    item = item,
                    torBoxEnabled = torBoxEnabled,
                    realDebridEnabled = realDebridEnabled,
                )
            }
            .map { (source, item) -> Triple(source, item, SourceTrustMapper.score(target, item)) }
            .sortedWith(
                compareByDescending<Triple<SourceResult, LibraryItemEntity, Int>> { it.third }
                    .thenBy { it.first.scraperName.lowercase() }
                    .thenBy { it.second.title.lowercase() },
            )
        val best = candidates.firstOrNull() ?: return null
        val score = best.third
        if (score < MEDIUM_CONFIDENCE_SCORE) return null
        val candidate = best.second
        return SourceRecommendation(
            source = best.first,
            candidate = candidate,
            score = score,
            confidence = SourceTrustMapper.confidenceLabel(score),
            summary = summary(target, candidate),
        )
    }

    private fun summary(target: LibraryItemEntity, candidate: LibraryItemEntity): String {
        val reasons = buildList {
            if (target.title.equals(candidate.title, ignoreCase = true)) add("exact title")
            if (target.author.isNotBlank() && target.author.equals(candidate.author, ignoreCase = true)) {
                add("matching author")
            }
            if (candidate.format.name != "UNKNOWN") add(candidate.format.name)
            if (candidate.fileSize > 0L) add("file size available")
        }
        return reasons.ifEmpty { listOf("best available title match") }
            .joinToString(" • ")
            .replaceFirstChar { it.uppercase() }
    }

    private const val MEDIUM_CONFIDENCE_SCORE = 80
}
