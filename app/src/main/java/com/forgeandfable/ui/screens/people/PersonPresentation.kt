package com.forgeandfable.ui.screens.people

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.ui.screens.detail.formatSeriesNumber

data class PeopleBrowseSections(
    val authorsHeading: String?,
    val narratorsHeading: String?,
) {
    val hasSections: Boolean get() = authorsHeading != null || narratorsHeading != null
}

fun personRoleLabel(kind: String): String =
    if (kind.equals("narrator", ignoreCase = true)) "Narrator" else "Author"

fun personDetailSubtitle(kind: String, itemCount: Int, hasError: Boolean): String {
    val role = personRoleLabel(kind)
    if (hasError || itemCount <= 0) return role
    val noun = if (itemCount == 1) "title" else "titles"
    return "$role · $itemCount $noun"
}

fun personItemSecondaryLine(kind: String, item: LibraryItemEntity): String? {
    val primary = if (kind.equals("narrator", ignoreCase = true)) {
        item.author.trim()
    } else {
        item.narrator.trim().takeIf { it.isNotBlank() }?.let { "Narrated by $it" }
    }
    val series = item.seriesName.trim().takeIf { it.isNotEmpty() }?.let { name ->
        item.seriesNumber?.let { "$name #${it.formatSeriesNumber()}" } ?: name
    }
    return listOfNotNull(primary?.takeIf { it.isNotEmpty() }, series)
        .joinToString(" · ")
        .takeIf { it.isNotBlank() }
}

fun personMediaTypeLabel(mediaType: MediaType): String = when (mediaType) {
    MediaType.AUDIOBOOK -> "Audiobook"
    MediaType.EBOOK -> "Ebook"
}

fun peopleBrowseSections(authors: List<String>, narrators: List<String>): PeopleBrowseSections =
    PeopleBrowseSections(
        authorsHeading = "Authors (${authors.size})".takeIf { authors.isNotEmpty() },
        narratorsHeading = "Narrators (${narrators.size})".takeIf { narrators.isNotEmpty() },
    )
