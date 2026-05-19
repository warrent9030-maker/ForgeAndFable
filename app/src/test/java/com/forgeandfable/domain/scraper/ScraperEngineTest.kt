package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.ScraperSourceType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ScraperEngineTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun searchUsesPostBodyQueryAndMapsInkAndEchoConvertedConfig() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "title": "The Obsidian Spire",
                          "author": "Elara Vance",
                          "url": "https://example.com/book.nzb",
                          "format": "m4b"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "Ink & Echo",
            configJson = internalPostConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            ScraperEngine(OkHttpClient()).search(config, "Obsidian")
        }

        assertTrue(result.isSuccess)
        val request = server.takeRequest()
        assertEquals("POST", request.method)
        assertEquals("/audiobook/search", request.path)
        assertEquals(
            """{"title":"Obsidian","author":"","limit":500}""",
            request.body.readUtf8(),
        )

        val item = result.getOrThrow().single()
        assertEquals("The Obsidian Spire", item.title)
        assertEquals("Elara Vance", item.author)
        assertEquals(MediaType.AUDIOBOOK, item.mediaType)
        assertEquals("https://example.com/book.nzb", item.remoteUrl)
    }

    @Test
    fun searchResolvesRelativeMediaUrlAgainstScraperBaseUrl() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "title": "The Relative Path",
                          "author": "Elara Vance",
                          "url": "/books/123/file.mp3",
                          "format": "mp3"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val baseUrl = server.url("/api/").toString().trimEnd('/')
        val config = ScraperConfigEntity(
            name = "Relative Source",
            configJson = internalPostConfig(baseUrl),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            ScraperEngine(OkHttpClient()).search(config, "Relative")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals(server.url("/books/123/file.mp3").toString(), item.remoteUrl)
    }

    @Test
    fun searchLeavesMagnetMediaUrlUnchanged() {
        val magnetUrl = "magnet:?xt=urn:btih:abc123&dn=The%20Magnetic%20Path"
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "title": "The Magnetic Path",
                          "author": "Elara Vance",
                          "url": "$magnetUrl",
                          "format": "epub"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val baseUrl = server.url("/api/").toString().trimEnd('/')
        val config = ScraperConfigEntity(
            name = "Magnet Source",
            configJson = internalPostConfig(baseUrl),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            ScraperEngine(OkHttpClient()).search(config, "Magnetic")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals(magnetUrl, item.remoteUrl)
    }

    @Test
    fun searchFallsBackToTopLevelDownloadUrlWhenMediaUrlPathIsMissing() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "id": "download-1",
                          "title": "The Download Field",
                          "author": "Elara Vance",
                          "downloadUrl": "/downloads/book.m4b",
                          "format": "m4b"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val baseUrl = server.url("/api/").toString().trimEnd('/')
        val config = ScraperConfigEntity(
            name = "Download Field Source",
            configJson = noMediaPathConfig(baseUrl),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            ScraperEngine(OkHttpClient()).search(config, "Download")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals(server.url("/downloads/book.m4b").toString(), item.remoteUrl)
    }

    private fun internalPostConfig(baseUrl: String): String =
        """
        {
          "name": "Ink & Echo",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "POST",
              "path": "/audiobook/search",
              "headers": {
                "Content-Type": "application/json"
              },
              "body": "{\"title\":\"{query}\",\"author\":\"\",\"limit\":500}",
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.url",
                "mediaUrlPath": "$.url",
                "formatPath": "$.format",
                "mediaTypeValue": "audiobook"
              }
            }
          }
        }
        """.trimIndent()

    private fun noMediaPathConfig(baseUrl: String): String =
        """
        {
          "name": "Download Field Source",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "GET",
              "path": "/search",
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.id",
                "formatPath": "$.format",
                "mediaTypeValue": "audiobook"
              }
            }
          }
        }
        """.trimIndent()
}
