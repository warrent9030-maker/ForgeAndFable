package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.BookSearchRanking

object DiscoverResultDeduper {

    fun dedupe(items: List<LibraryItemEntity>): List<LibraryItemEntity> {
        val merged = linkedMapOf<String, LibraryItemEntity>()
        val aliases = mutableMapOf<String, String>()
        items.forEach { item ->
            val keys = stableKeys(item)
            val existingKey = keys.firstNotNullOfOrNull { aliases[it] }
            if (existingKey == null) {
                val primaryKey = keys.first()
                merged[primaryKey] = item
                keys.forEach { aliases[it] = primaryKey }
            } else {
                merged[existingKey] = mergeBetter(existing = merged.getValue(existingKey), candidate = item)
                keys.forEach { aliases[it] = existingKey }
            }
        }
        return merged.values.toList()
    }

    private fun stableKeys(item: LibraryItemEntity): List<String> {
        val keys = mutableListOf<String>()
        val sourceId = item.sourceId.trim()
        if (sourceId.isNotBlank()) {
            keys += "source:${item.source.name.lowercase()}:$sourceId"
        }
        if (item.mediaType == MediaType.EBOOK) {
            val title = item.title.normalizedForMatch()
            val author = item.author.normalizedAuthorForMatch()
            if (title.isNotBlank() && author.isNotBlank()) {
                keys += "ebook:$title:$author"
            }
        }
        if (keys.isEmpty()) {
            keys += "title:${item.title.normalizedForMatch()}:${item.author.normalizedForMatch()}"
        }
        return keys
    }

    private fun mergeBetter(existing: LibraryItemEntity, candidate: LibraryItemEntity): LibraryItemEntity {
        val primary = if (isGoogleOpenLibraryEbookDuplicate(existing, candidate)) {
            listOf(existing, candidate).first { it.source == ContentSource.GOOGLE_BOOKS }
        } else if (qualityScore(candidate) > qualityScore(existing)) {
            candidate
        } else {
            existing
        }
        val secondary = if (primary == existing) candidate else existing
        return primary.copy(
            description = primary.description.ifBlank { secondary.description },
            coverUrl = primary.coverUrl ?: secondary.coverUrl,
            pageCount = primary.pageCount.takeIf { it > 0 } ?: secondary.pageCount,
            remoteUrl = primary.remoteUrl ?: secondary.remoteUrl,
        )
    }

    private fun isGoogleOpenLibraryEbookDuplicate(
        existing: LibraryItemEntity,
        candidate: LibraryItemEntity,
    ): Boolean {
        if (existing.mediaType != MediaType.EBOOK || candidate.mediaType != MediaType.EBOOK) return false
        val sources = setOf(existing.source, candidate.source)
        return sources == setOf(ContentSource.GOOGLE_BOOKS, ContentSource.OPEN_LIBRARY)
    }

    private fun qualityScore(item: LibraryItemEntity): Int {
        val coverScore = if (!item.coverUrl.isNullOrBlank()) 100 else 0
        val descriptionScore = if (item.description.isNotBlank()) 20 else 0
        val pageCountScore = if (item.pageCount > 0) 10 else 0
        val authorScore = if (item.author.normalizedForMatch() != "unknown author") 10 else 0
        return coverScore + descriptionScore + pageCountScore + authorScore
    }

    private fun String.normalizedAuthorForMatch(): String {
        val normalized = normalizedForMatch()
        return normalized
            .removeSuffix(" junior")
            .removeSuffix(" senior")
            .removeSuffix(" jr")
            .removeSuffix(" sr")
            .trim()
    }

    private fun String.normalizedForMatch(): String =
        BookSearchRanking.normalize(this)
}
