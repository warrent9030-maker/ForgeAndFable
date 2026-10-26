package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.player.DebridCacheHints
import com.forgeandfable.domain.search.EbookFormatPreference
import com.forgeandfable.domain.search.SourceResultRanker
import java.util.Locale

object SourceTrustMapper {
    fun score(
        target: LibraryItemEntity,
        candidate: LibraryItemEntity,
        torBoxEnabled: Boolean = false,
        realDebridEnabled: Boolean = false,
    ): Int {
        val targetTitle = target.title.normalized()
        val targetAuthor = target.author.normalized()
        val candidateTitle = candidate.title.normalized()
        val candidateAuthor = candidate.author.normalized()
        var score = 0
        if (candidateTitle == targetTitle) score += 120
        if (candidateTitle.contains(targetTitle) || targetTitle.contains(candidateTitle)) score += 60
        targetTitle.split(" ").filter { it.length > 2 }.forEach { token ->
            if (candidateTitle.contains(token)) score += 8
        }
        if (targetAuthor.isNotBlank() && candidateAuthor == targetAuthor) score += 50
        if (targetAuthor.isNotBlank() && candidateAuthor.contains(targetAuthor)) score += 25
        if (targetAuthor.isNotBlank() && candidateTitle.contains(targetAuthor)) score += 8
        if (candidate.format == target.format) score += 18
        if (candidate.format == MediaFormat.M4B) score += 8
        if (candidate.mediaType == MediaType.EBOOK) score += EbookFormatPreference.sourceScore(candidate.format)
        if (candidate.fileSize > 0L) score += 10
        if (candidate.downloadStatus == DownloadStatus.READY || candidate.downloadStatus == DownloadStatus.DOWNLOADED) score += 20
        score += DebridCacheHints.fromDescription(candidate.description)
            .cacheScoreBoost(torBoxEnabled = torBoxEnabled, realDebridEnabled = realDebridEnabled)
        score += candidate.sourceQuality?.rankingBoost() ?: 0
        if (candidate.author.equals("Unknown", ignoreCase = true)) score -= 25
        if (candidate.title.contains("collection", ignoreCase = true)) score -= 20
        if (candidate.title.contains("complete", ignoreCase = true) && !target.title.contains("complete", ignoreCase = true)) score -= 10
        return score
    }

    /**
     * Orders one source's hits for [target]: title-and-author matches first, then
     * title matches, then the rest. Inside each tier the trust [score] decides, so a
     * cached, well-formed copy leads its tier instead of whatever the source sent first.
     */
    fun rank(
        target: LibraryItemEntity,
        items: List<LibraryItemEntity>,
        torBoxEnabled: Boolean = false,
        realDebridEnabled: Boolean = false,
    ): List<LibraryItemEntity> {
        val scores = items.associateWith { score(target, it, torBoxEnabled, realDebridEnabled) }
        return SourceResultRanker.rank(
            items = items,
            title = target.title,
            author = target.author,
            titleOf = LibraryItemEntity::title,
            authorOf = LibraryItemEntity::author,
            thenBy = compareByDescending<LibraryItemEntity> { scores.getValue(it) }
                .thenBy { it.format.name }
                .thenBy { it.title.lowercase() },
        )
    }

    fun confidenceLabel(score: Int): String = when {
        score >= 130 -> "High confidence"
        score >= 80 -> "Medium confidence"
        else -> "Low confidence"
    }

    fun trustLabel(target: LibraryItemEntity, candidate: LibraryItemEntity): String =
        confidenceLabel(score(target, candidate))

    fun collapseDuplicates(items: List<LibraryItemEntity>): List<LibraryItemEntity> =
        items.distinctBy { item ->
            listOf(
                item.source.name,
                item.sourceId.ifBlank { item.remoteUrl.orEmpty() },
                item.format.name,
                item.fileSize.toString(),
                item.title.normalized(),
            ).joinToString("|")
        }

    private fun String.normalized(): String =
        lowercase(Locale.US)
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
            .replace(Regex("""\s+"""), " ")
}
