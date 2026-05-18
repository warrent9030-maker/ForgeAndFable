package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity

object DiscoverResultDeduper {

    fun dedupe(items: List<LibraryItemEntity>): List<LibraryItemEntity> {
        val seen = mutableSetOf<String>()
        return items.filter { item ->
            val key = stableKey(item)
            seen.add(key)
        }
    }

    private fun stableKey(item: LibraryItemEntity): String {
        val sourceId = item.sourceId.trim()
        if (sourceId.isNotBlank()) {
            return "source:${item.source.name.lowercase()}:$sourceId"
        }
        return "title:${item.title.normalizedForMatch()}:${item.author.normalizedForMatch()}"
    }

    private fun String.normalizedForMatch(): String =
        lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
}
