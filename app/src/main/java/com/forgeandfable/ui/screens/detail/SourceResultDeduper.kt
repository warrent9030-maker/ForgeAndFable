package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.BookSearchRanking

/**
 * Collapses near-duplicate [LibraryItemEntity] rows in the Book Detail "find a download"
 * list. The custom-scraper upstream (Forge & Fable Best Search) returns up to 500 raw
 * results per query, often with the same book indexed under several slightly-different
 * titles, casings, or source labels. Without deduplication users see 5+ rows that all
 * say "Brave New Wo..." which is unusable.
 *
 * Strategy:
 *   - Canonical key = `normalize(title) + format` (author deliberately excluded from
 *     the key because the upstream occasionally swaps author on the same title).
 *   - When multiple rows share a key, keep the one with the highest quality score,
 *     falling back to the largest file size, falling back to first-seen.
 *   - Within the kept row, normalize the title casing to title-case for display, and
 *     keep the original `sourceId` / `remoteUrl` so the "Add & Download" button still
 *     works on the surviving entry.
 */
object SourceResultDeduper {

    /**
     * Canonicalizes the title for display and equality. Collapses "Brave new world",
     * "BRAVE NEW WORLD", "Brave New World" → "Brave New World" for human reading,
     * and produces a stable lowercase key for grouping.
     */
    fun canonicalTitle(raw: String): String {
        val cleaned = raw.trim()
        if (cleaned.isEmpty()) return cleaned
        // Title-case each whitespace-separated token; lowercase the rest of each token.
        // Hyphens, apostrophes, and other in-word punctuation are preserved as-is.
        return cleaned.split(Regex("\\s+")).joinToString(" ") { token ->
            if (token.isEmpty()) token
            else token[0].uppercaseChar() + token.substring(1).lowercase()
        }
    }

    private fun canonicalKey(title: String, format: MediaFormat): String =
        BookSearchRanking.normalize(title) + "|" + format.name

    private fun qualityScore(item: LibraryItemEntity): Int {
        // If the upstream populated qualityScore it'd be on the entity; we don't have
        // it on LibraryItemEntity, so use a stable proxy: prefer known-size + audiobook
        // ordering, since the ranker already pushes audiobooks up the list.
        var score = 0
        if (item.fileSize > 0L) score += 1
        if (item.mediaType == MediaType.AUDIOBOOK) score += 1
        return score
    }

    /**
     * Returns a deduplicated copy of [items], preserving the input order of the
     * surviving entries.
     */
    fun dedupe(items: List<LibraryItemEntity>): List<LibraryItemEntity> {
        val byKey = linkedMapOf<String, LibraryItemEntity>()
        items.forEach { item ->
            val key = canonicalKey(item.title, item.format)
            val existing = byKey[key]
            byKey[key] = if (existing == null) {
                item.copy(title = canonicalTitle(item.title))
            } else {
                pickBetter(existing, item)
            }
        }
        return byKey.values.toList()
    }

    private fun pickBetter(
        a: LibraryItemEntity,
        b: LibraryItemEntity,
    ): LibraryItemEntity {
        val scoreA = qualityScore(a)
        val scoreB = qualityScore(b)
        if (scoreA != scoreB) return if (scoreA > scoreB) a else b
        if (a.fileSize != b.fileSize) return if (a.fileSize > b.fileSize) a else b
        return a
    }
}