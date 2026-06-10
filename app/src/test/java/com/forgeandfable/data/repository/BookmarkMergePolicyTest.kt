package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.BookmarkEntity
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarkMergePolicyTest {
    @Test
    fun mergeNearbyUpdatesPositionAndKeepsExistingNoteWhenIncomingNoteBlank() {
        val existing = bookmark(
            id = 7L,
            positionMs = 10_000L,
            label = "Chapter 1",
            note = "Remember this",
            updatedAt = 1L,
        )
        val incoming = bookmark(
            id = 0L,
            positionMs = 12_000L,
            label = "",
            note = "",
            updatedAt = 2L,
        )

        val merged = BookmarkMergePolicy.mergeNearby(existing, incoming, now = 99L)

        assertEquals(7L, merged.id)
        assertEquals(12_000L, merged.positionMs)
        assertEquals("Chapter 1", merged.label)
        assertEquals("Remember this", merged.note)
        assertEquals(99L, merged.updatedAt)
    }

    @Test
    fun mergeNearbyUsesIncomingLabelAndNoteWhenProvided() {
        val merged = BookmarkMergePolicy.mergeNearby(
            existing = bookmark(label = "Old", note = "Old note"),
            incoming = bookmark(label = "New", note = "New note"),
            now = 5L,
        )

        assertEquals("New", merged.label)
        assertEquals("New note", merged.note)
    }

    private fun bookmark(
        id: Long = 1L,
        positionMs: Long = 0L,
        label: String = "",
        note: String = "",
        updatedAt: Long = 0L,
    ): BookmarkEntity =
        BookmarkEntity(
            id = id,
            libraryItemId = 42L,
            mediaType = MediaType.AUDIOBOOK,
            positionMs = positionMs,
            label = label,
            note = note,
            updatedAt = updatedAt,
        )
}
