package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.BookmarkEntity

object BookmarkMergePolicy {
    fun mergeNearby(existing: BookmarkEntity, incoming: BookmarkEntity, now: Long): BookmarkEntity =
        existing.copy(
            positionMs = incoming.positionMs,
            scrollFraction = incoming.scrollFraction,
            label = incoming.label.ifBlank { existing.label },
            note = incoming.note.ifBlank { existing.note },
            updatedAt = now,
        )
}
