package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.model.GoogleBookImageLinks
import com.forgeandfable.data.remote.model.GoogleBookItem
import com.forgeandfable.data.remote.model.GoogleBookVolumeInfo
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class GoogleBooksMapperTest {

    @Test
    fun mapsVolumeMetadataAndUpgradesThumbnailToHttps() {
        val entity = GoogleBooksMapper.toLibraryItemEntity(
            GoogleBookItem(
                id = "abc123",
                volumeInfo = GoogleBookVolumeInfo(
                    title = "Harry Potter and the Sorcerer's Stone",
                    authors = listOf("J. K. Rowling"),
                    description = "<p>A young wizard discovers his legacy.</p>",
                    pageCount = 320,
                    publishedDate = "1998-09-01",
                    imageLinks = GoogleBookImageLinks(
                        thumbnail = "http://books.google.com/cover.jpg",
                    ),
                    canonicalVolumeLink = "https://books.google.com/books/about/Harry.html",
                ),
            ),
        )

        assertNotNull(entity)
        assertEquals("Harry Potter and the Sorcerer's Stone", entity!!.title)
        assertEquals("J. K. Rowling", entity.author)
        assertEquals("A young wizard discovers his legacy.", entity.description)
        assertEquals("https://books.google.com/cover.jpg", entity.coverUrl)
        assertEquals(MediaType.EBOOK, entity.mediaType)
        assertEquals(ContentSource.GOOGLE_BOOKS, entity.source)
        assertEquals("abc123", entity.sourceId)
        assertEquals(320, entity.pageCount)
        assertEquals("https://books.google.com/books/about/Harry.html", entity.remoteUrl)
    }
}
