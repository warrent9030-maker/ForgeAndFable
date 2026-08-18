package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaType

/** Resolves Android Auto MEDIA_PLAY_FROM_SEARCH queries to a library audiobook. */
internal object CarVoiceSearchPolicy {
    fun match(query: String, items: List<LibraryItemEntity>): LibraryItemEntity? {
        val needle = query.trim()
        if (needle.isEmpty()) return null
        val audiobooks = items.filter { it.mediaType == MediaType.AUDIOBOOK }
        return audiobooks.firstOrNull { it.title.equals(needle, ignoreCase = true) }
            ?: audiobooks.firstOrNull { it.title.contains(needle, ignoreCase = true) }
            ?: audiobooks.firstOrNull { it.author.contains(needle, ignoreCase = true) }
    }
}
