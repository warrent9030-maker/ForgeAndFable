package com.forgeandfable.data.repository

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.GoogleBooksApi
import com.forgeandfable.data.remote.model.GoogleBookItem
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType

class GoogleBooksRepository(
    private val googleBooksApi: GoogleBooksApi,
) {
    suspend fun search(query: String): Result<List<LibraryItemEntity>> = runCatching {
        googleBooksApi.search(query).getOrThrow()
            .mapNotNull { GoogleBooksMapper.toLibraryItemEntity(it) }
    }
}

object GoogleBooksMapper {
    fun toLibraryItemEntity(item: GoogleBookItem): LibraryItemEntity? {
        val info = item.volumeInfo
        val title = info.title.trim()
        if (title.isBlank()) return null

        val authors = info.authors
            ?.filter { it.isNotBlank() }
            ?.joinToString(", ")
            ?: "Unknown Author"

        val coverUrl = listOfNotNull(info.imageLinks?.thumbnail, info.imageLinks?.smallThumbnail)
            .firstOrNull()
            ?.toHttps()

        val sourceId = item.id.ifBlank {
            info.industryIdentifiers
                ?.firstNotNullOfOrNull { it.identifier?.takeIf(String::isNotBlank) }
                ?: "$title-$authors"
        }

        return LibraryItemEntity(
            title = title,
            author = authors,
            description = info.description.orEmpty().stripHtml(),
            coverUrl = coverUrl,
            mediaType = MediaType.EBOOK,
            format = MediaFormat.EPUB,
            source = ContentSource.GOOGLE_BOOKS,
            sourceId = sourceId,
            pageCount = info.pageCount ?: 0,
            remoteUrl = info.canonicalVolumeLink ?: info.infoLink,
        )
    }

    private fun String.toHttps(): String =
        if (startsWith("http://", ignoreCase = true)) {
            "https://" + substringAfter("://")
        } else {
            this
        }

    private fun String.stripHtml(): String =
        replace(Regex("<[^>]+>"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
}
