package com.forgeandfable.ui.screens.home

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType

/** Whether an in-progress title on Home is picked up by reading or by listening. */
enum class ContinueKind { READ, LISTEN }

/**
 * Decides how Home's "continue" card and rows present a title: an ebook
 * opens the reader at its saved position, an audiobook plays. Each item is
 * decided on its own, so a list mixing both stays right for every row.
 */
object ContinueCardPolicy {
    private val EBOOK_FORMATS = setOf(MediaFormat.EPUB, MediaFormat.PDF, MediaFormat.MOBI, MediaFormat.AZW3)

    /** An ebook file format wins over the media type, so a mislabelled EPUB is never handed to the player. */
    fun kindFor(item: LibraryItemEntity): ContinueKind =
        if (item.mediaType == MediaType.AUDIOBOOK && item.format !in EBOOK_FORMATS) ContinueKind.LISTEN else ContinueKind.READ

    fun heading(kind: ContinueKind): String = when (kind) {
        ContinueKind.READ -> "CONTINUE READING"
        ContinueKind.LISTEN -> "CONTINUE LISTENING"
    }

    fun actionDescription(kind: ContinueKind, title: String): String = when (kind) {
        ContinueKind.READ -> "Read $title"
        ContinueKind.LISTEN -> "Play $title"
    }

    /** Title for the rows under the hero card. */
    fun recentSectionTitle(kinds: Collection<ContinueKind>): String = when {
        kinds.isNotEmpty() && kinds.all { it == ContinueKind.READ } -> "Recently read"
        kinds.isNotEmpty() && kinds.all { it == ContinueKind.LISTEN } -> "Recently played"
        else -> "Pick up where you left off"
    }
}
