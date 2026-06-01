package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.ScraperSourceType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
            testEngine().search(config, "Obsidian")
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
            testEngine().search(config, "Relative")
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
            testEngine().search(config, "Magnetic")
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
            testEngine().search(config, "Download")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals(server.url("/downloads/book.m4b").toString(), item.remoteUrl)
    }

    @Test
    fun torBoxBackedConfigMapsDirectStorageResultAsTorBoxSource() {
        val torBoxUrl = "https://storage.torbox.app/direct/book.m4b"
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "id": "torbox-result-1",
                          "title": "The Direct Path",
                          "author": "Elara Vance",
                          "url": "$torBoxUrl",
                          "format": "m4b"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "Forge & Fable Best Search - Audiobooks + Ebooks (TorBox)",
            description = "TorBox-backed best search",
            configJson = internalPostConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Direct")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals(ContentSource.TORBOX, item.source)
        assertEquals(torBoxUrl, item.sourceId)
        assertEquals(torBoxUrl, item.remoteUrl)
    }

    @Test
    fun torBoxNamedConfigDoesNotMapExternalHttpResultAsTorBoxSource() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "id": "external-result-1",
                          "title": "The External Path",
                          "author": "Elara Vance",
                          "url": "https://example.com/book.m4b",
                          "format": "m4b"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "Forge & Fable Best Search - Audiobooks + Ebooks (TorBox)",
            description = "TorBox-backed best search",
            configJson = internalPostConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "External")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals(ContentSource.CUSTOM_SCRAPER, item.source)
        assertEquals("https://example.com/book.m4b", item.remoteUrl)
    }

    @Test
    fun searchMapsOptionalSourceMetadataToFileSizeAndDescription() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "id": "best-search-1",
                          "title": "The Useful Result",
                          "author": "Elara Vance",
                          "url": "https://example.com/book.m4b",
                          "format": "m4b",
                          "sizeBytes": 1610612736,
                          "posted": "2026-05-28",
                          "sourceLabel": "Forge & Fable Best Search",
                          "serviceLabel": "TorBox",
                          "resolverLabel": "Direct",
                          "compatibilityLabel": "Audiobook",
                          "qualityTier": "Standard",
                          "qualityScore": 84,
                          "debridCache": true,
                          "requiresTorBoxPro": true,
                          "usenetOnly": true,
                          "seeders": 12,
                          "tags": ["MP3", "Unabridged"]
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "Metadata Source",
            configJson = metadataConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Useful")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals(1_610_612_736L, item.fileSize)
        assertTrue(item.description.contains("TorBox"))
        assertTrue(item.description.contains("Forge & Fable Best Search"))
        assertTrue(item.description.contains("Standard"))
        assertTrue(item.description.contains("Cached"))
        assertTrue(item.description.contains("TorBox Pro"))
        assertTrue(item.description.contains("Usenet"))
        assertTrue(item.description.contains("12 seeders"))
        assertTrue(item.description.contains("1.5 GB"))
        assertTrue(item.description.contains("Posted 2026-05-28"))
        assertTrue(item.description.contains("MP3"))
    }

    @Test
    fun searchEncodesGetQueryParameters() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "id": "encoded-1",
                          "title": "Harry Potter & Dune",
                          "author": "Mixed",
                          "url": "https://example.com/book.epub",
                          "format": "epub"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "Encoded Query Source",
            configJson = getQueryConfig(server.url("/api/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Harry Potter & Dune")
        }

        assertTrue(result.isSuccess)
        val request = server.takeRequest()
        assertEquals("/api/search?q=Harry%20Potter%20%26%20Dune&type=audiobook", request.path)
    }

    @Test
    fun searchEncodesInlineQueryTemplate() {
        server.enqueue(okResponse())

        val config = ScraperConfigEntity(
            name = "Inline Query Source",
            configJson = inlineQueryConfig(server.url("/api/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Harry Potter & Dune")
        }

        assertTrue(result.isSuccess)
        val request = server.takeRequest()
        assertEquals("/api/search?q=Harry%20Potter%20%26%20Dune&type=audiobook", request.path)
    }

    @Test
    fun searchBlocksPrivateHostsByDefault() {
        val config = ScraperConfigEntity(
            name = "Local Source",
            configJson = getQueryConfig("https://127.0.0.1:1234"),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            ScraperEngine(OkHttpClient()).search(config, "Blocked")
        }

        assertFalse(result.isSuccess)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("public host"))
    }

    @Test
    fun searchBlocksUnsafeHeaders() {
        val config = ScraperConfigEntity(
            name = "Unsafe Header Source",
            configJson = unsafeHeaderConfig(server.url("/api/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Blocked")
        }

        assertFalse(result.isSuccess)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("Authorization"))
    }

    private fun testEngine(): ScraperEngine =
        ScraperEngine(OkHttpClient(), allowPrivateHosts = true)

    private fun okResponse(): MockResponse =
        MockResponse()
            .setResponseCode(200)
            .setBody(
                """
                {
                  "results": [
                    {
                      "id": "ok-1",
                      "title": "OK",
                      "author": "Tester",
                      "url": "https://example.com/book.epub",
                      "format": "epub"
                    }
                  ]
                }
                """.trimIndent(),
            )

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

    private fun metadataConfig(baseUrl: String): String =
        """
        {
          "name": "Metadata Source",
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
                "mediaUrlPath": "$.url",
                "formatPath": "$.format",
                "mediaTypeValue": "audiobook",
                "fileSizePath": "$.sizeBytes",
                "postedDatePath": "$.posted",
                "sourceLabelPath": "$.sourceLabel",
                "serviceLabelPath": "$.serviceLabel",
                "resolverLabelPath": "$.resolverLabel",
                "compatibilityLabelPath": "$.compatibilityLabel",
                "qualityTierPath": "$.qualityTier",
                "qualityScorePath": "$.qualityScore",
                "debridCachePath": "$.debridCache",
                "requiresTorBoxProPath": "$.requiresTorBoxPro",
                "usenetOnlyPath": "$.usenetOnly",
                "seedersPath": "$.seeders",
                "tagsPath": "$.tags"
              }
            }
          }
        }
        """.trimIndent()

    private fun getQueryConfig(baseUrl: String): String =
        """
        {
          "name": "Encoded Query Source",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "GET",
              "path": "/search",
              "params": {
                "q": "{query}",
                "type": "audiobook"
              },
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.id",
                "mediaUrlPath": "$.url",
                "formatPath": "$.format"
              }
            }
          }
        }
        """.trimIndent()

    private fun inlineQueryConfig(baseUrl: String): String =
        """
        {
          "name": "Inline Query Source",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "GET",
              "path": "/search?q={query}&type=audiobook",
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.id",
                "mediaUrlPath": "$.url",
                "formatPath": "$.format"
              }
            }
          }
        }
        """.trimIndent()

    private fun unsafeHeaderConfig(baseUrl: String): String =
        """
        {
          "name": "Unsafe Header Source",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "GET",
              "path": "/search",
              "headers": {
                "Authorization": "Bearer embedded-token"
              },
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.id"
              }
            }
          }
        }
        """.trimIndent()
}
