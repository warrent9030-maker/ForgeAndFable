package com.forgeandfable.ui.screens.discover

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.search.BookSearchRanking

object DiscoverEbookResultMerger {

    fun merge(
        googleBooks: List<LibraryItemEntity>,
        openLibrary: List<LibraryItemEntity>,
    ): List<LibraryItemEntity> {
        if (googleBooks.isEmpty()) return openLibrary

        val googleKeys = googleBooks
            .filter { it.source == ContentSource.GOOGLE_BOOKS && it.mediaType == MediaType.EBOOK }
            .mapNotNull { it.ebookMatchKey() }
            .toSet()

        val matchingOpenLibrary = openLibrary.filter { item ->
            item.source == ContentSource.OPEN_LIBRARY &&
                item.mediaType == MediaType.EBOOK &&
                item.ebookMatchKey() in googleKeys
        }

        return googleBooks + matchingOpenLibrary
    }

    private fun LibraryItemEntity.ebookMatchKey(): String? {
        val title = BookSearchRanking.normalize(title)
        val author = normalizeAuthor(author)
        return if (title.isBlank() || author.isBlank()) null else "$title:$author"
    }

    private fun normalizeAuthor(author: String): String =
        BookSearchRanking.normalize(author)
            .removeSuffix(" junior")
            .removeSuffix(" senior")
            .removeSuffix(" jr")
            .removeSuffix(" sr")
            .trim()
}
