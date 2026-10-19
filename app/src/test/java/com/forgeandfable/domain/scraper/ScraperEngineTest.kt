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
    fun searchFillsTitleAndAuthorPlaceholdersSeparately() {
        server.enqueue(resultsResponse("inequality", "This is what inequality looks like"))
        server.enqueue(resultsResponse("encoded", "Harry Potter & Dune"))

        val baseUrl = server.url("/").toString().trimEnd('/')
        val postConfig = ScraperConfigEntity(
            name = "Title Author Source",
            configJson = titleAuthorPostConfig(baseUrl),
            sourceType = ScraperSourceType.PASTED_JSON,
        )
        val getConfig = ScraperConfigEntity(
            name = "Title Author Query Source",
            configJson = titleAuthorGetConfig(baseUrl),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val postResult = kotlinx.coroutines.runBlocking {
            testEngine().search(
                postConfig,
                query = "This is what inequality looks like Youyenn Teo",
                title = "This is what inequality looks like",
                author = "Youyenn Teo",
            )
        }
        val getResult = kotlinx.coroutines.runBlocking {
            testEngine().search(
                getConfig,
                query = "Harry Potter & Dune Youyenn Teo",
                title = "Harry Potter & Dune",
                author = "Youyenn Teo",
            )
        }

        assertTrue(postResult.isSuccess)
        assertTrue(getResult.isSuccess)
        val post = server.takeRequest()
        assertEquals("POST", post.method)
        assertEquals(
            """{"title":"This is what inequality looks like","author":"","limit":20}""",
            post.body.readUtf8(),
        )
        assertEquals(
            "/search?title=Harry%20Potter%20%26%20Dune&author=&type=audiobook",
            server.takeRequest().path,
        )
        assertEquals(2, server.requestCount)
    }

    @Test
    fun searchUsesRawQueryForTitleWhenBookMetadataIsMissing() {
        server.enqueue(emptyResultsResponse())

        val config = ScraperConfigEntity(
            name = "Title Author Source",
            configJson = titleAuthorPostConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "This is what inequality looks like Youyenn Teo")
        }

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().isEmpty())
        assertEquals(1, server.requestCount)
        assertEquals(
            """{"title":"This is what inequality looks like Youyenn Teo","author":"","limit":20}""",
            server.takeRequest().body.readUtf8(),
        )
    }

    @Test
    fun searchDecodesHtmlEntitiesInParsedTitleAndAuthor() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "id": "greek-gods",
                          "title": "Percy Jackson&#39;s Greek Gods",
                          "author": "Rick &amp; Riordan",
                          "url": "https://example.com/greek-gods.mp3",
                          "format": "mp3"
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "Title Author Source",
            configJson = titleAuthorPostConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Percy Jackson's Greek Gods", title = "Percy Jackson's Greek Gods")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals("Percy Jackson's Greek Gods", item.title)
        assertEquals("Rick & Riordan", item.author)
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
    fun searchToleratesObjectDebridCacheField() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "title": "Test Book",
                          "author": "Tester",
                          "infoHash": "abae8814f4b7af65cca58926c841deca3e5af1bd",
                          "magnetUrl": "magnet:?xt=urn:btih:abae8814f4b7af65cca58926c841deca3e5af1bd",
                          "format": "M4B",
                          "sizeBytes": 1084479242,
                          "debridCache": {}
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "AudiobookBay",
            configJson = audiobookBayPostConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "test")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertEquals("Test Book", item.title)
        assertTrue(item.remoteUrl.orEmpty().startsWith("magnet:"))
        assertFalse(item.description.contains("Cached"))
        assertFalse(item.description.contains("TorBox cached"))
    }

    @Test
    fun searchMapsObjectDebridCacheProvidersToLabels() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(
                    """
                    {
                      "results": [
                        {
                          "title": "Hail Mary",
                          "author": "Andy Weir",
                          "infoHash": "abae8814f4b7af65cca58926c841deca3e5af1bd",
                          "magnetUrl": "magnet:?xt=urn:btih:abae8814f4b7af65cca58926c841deca3e5af1bd",
                          "format": "M4B",
                          "debridCache": { "torbox": false, "realdebrid": true }
                        }
                      ]
                    }
                    """.trimIndent(),
                ),
        )

        val config = ScraperConfigEntity(
            name = "AudiobookBay",
            configJson = audiobookBayPostConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Hail")
        }

        assertTrue(result.isSuccess)
        val item = result.getOrThrow().single()
        assertTrue(item.description.contains("Real-Debrid cached"))
        assertFalse(item.description.contains("TorBox cached"))
        assertFalse(item.description.contains("Not cached"))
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
        assertTrue(item.description.contains("TorBox cached"))
        assertTrue(item.description.contains("Real-Debrid cached"))
        assertTrue(item.description.contains("TorBox Pro"))
        assertTrue(item.description.contains("Usenet"))
        assertTrue(item.description.contains("12 seeders"))
        assertTrue(item.description.contains("1.5 GB"))
        assertTrue(item.description.contains("Posted 2026-05-28"))
        assertTrue(item.description.contains("MP3"))
        assertEquals(84, item.sourceQuality?.score)
        assertEquals("Standard", item.sourceQuality?.tier)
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
    fun searchPaginatesWithOffsetUntilEmptyPage() {
        server.enqueue(resultsResponse("one", "One"))
        server.enqueue(resultsResponse("two", "Two"))
        server.enqueue(emptyResultsResponse())

        val config = ScraperConfigEntity(
            name = "Offset Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "offset",
                  "paramName": "offset",
                  "pageSize": 2,
                  "maxPages": 5,
                  "interRequestDelayMs": 0
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("One", "Two"), result.getOrThrow().map { it.title })
        assertEquals("/api/search?q=Magic&offset=0", server.takeRequest().path)
        assertEquals("/api/search?q=Magic&offset=2", server.takeRequest().path)
        assertEquals("/api/search?q=Magic&offset=4", server.takeRequest().path)
    }

    @Test
    fun searchPaginatesWithPageNumbersAndStopsAtMaxPages() {
        server.enqueue(resultsResponse("one", "One"))
        server.enqueue(resultsResponse("two", "Two"))

        val config = ScraperConfigEntity(
            name = "Page Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "page",
                  "paramName": "page",
                  "pageSize": 1,
                  "maxPages": 2,
                  "interRequestDelayMs": 0
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("One", "Two"), result.getOrThrow().map { it.title })
        assertEquals("/api/search?q=Magic&page=1", server.takeRequest().path)
        assertEquals("/api/search?q=Magic&page=2", server.takeRequest().path)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun searchPaginatesWithCursorUntilCursorIsNull() {
        server.enqueue(cursorResultsResponse("one", "One", "next-1"))
        server.enqueue(cursorResultsResponse("two", "Two", null))

        val config = ScraperConfigEntity(
            name = "Cursor Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "cursor",
                  "paramName": "cursor",
                  "cursorPath": "$.next",
                  "interRequestDelayMs": 0
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("One", "Two"), result.getOrThrow().map { it.title })
        assertEquals("/api/search?q=Magic", server.takeRequest().path)
        assertEquals("/api/search?q=Magic&cursor=next-1", server.takeRequest().path)
    }

    @Test
    fun searchDedupesResultsAcrossPagesBySourceAndSourceId() {
        server.enqueue(resultsResponse("same-id", "First"))
        server.enqueue(resultsResponse("same-id", "Duplicate"))
        server.enqueue(emptyResultsResponse())

        val config = ScraperConfigEntity(
            name = "Dedup Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "page",
                  "paramName": "page",
                  "maxPages": 3,
                  "interRequestDelayMs": 0
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("First"), result.getOrThrow().map { it.title })
    }

    @Test
    fun searchTruncatesAtMaxTotalItems() {
        server.enqueue(twoResultsResponse())

        val config = ScraperConfigEntity(
            name = "Limited Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "offset",
                  "paramName": "offset",
                  "maxTotalItems": 1,
                  "interRequestDelayMs": 0
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("One"), result.getOrThrow().map { it.title })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun searchReturnsFailureWhenFirstPaginatedPageFails() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("{}"))

        val config = ScraperConfigEntity(
            name = "Failing Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "page",
                  "paramName": "page",
                  "interRequestDelayMs": 0
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertFalse(result.isSuccess)
    }

    @Test
    fun searchReturnsPartialResultsWhenLaterPaginatedPageFails() {
        server.enqueue(resultsResponse("one", "One"))
        server.enqueue(MockResponse().setResponseCode(500).setBody("{}"))

        val config = ScraperConfigEntity(
            name = "Partial Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "page",
                  "paramName": "page",
                  "interRequestDelayMs": 0
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("One"), result.getOrThrow().map { it.title })
    }

    @Test
    fun searchTreatsNonePaginationAsSinglePage() {
        server.enqueue(resultsResponse("one", "One"))

        val config = ScraperConfigEntity(
            name = "None Source",
            configJson = paginatedGetConfig(
                baseUrl = server.url("/api/").toString().trimEnd('/'),
                paginationJson = """
                {
                  "strategy": "none",
                  "paramName": "page"
                }
                """.trimIndent(),
            ),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Magic")
        }

        assertTrue(result.isSuccess)
        assertEquals(listOf("One"), result.getOrThrow().map { it.title })
        assertEquals(1, server.requestCount)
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
    fun searchDoesNotFollowRedirectsEvenWhenClientWould() {
        server.enqueue(
            MockResponse()
                .setResponseCode(302)
                .addHeader("Location", server.url("/secret").toString()),
        )
        server.enqueue(okResponse())

        val config = ScraperConfigEntity(
            name = "Redirect Source",
            configJson = getQueryConfig(server.url("/api/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )
        val followingClient = OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .build()

        val result = kotlinx.coroutines.runBlocking {
            ScraperEngine(followingClient, allowPrivateHosts = true).search(config, "Magic")
        }

        assertFalse(result.isSuccess)
        assertTrue(
            result.exceptionOrNull()?.message.orEmpty().contains("redirect", ignoreCase = true),
        )
        assertEquals(1, server.requestCount)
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

    @Test
    fun searchFailsClearlyWhenProviderReturnsHtmlPage() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/html")
                .setBody("<!DOCTYPE html><html><body><h1>AudiobookBay</h1></body></html>"),
        )

        val config = ScraperConfigEntity(
            name = "AudiobookBay",
            configJson = getQueryConfig(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking {
            testEngine().search(config, "Dune")
        }

        assertFalse(result.isSuccess)
        assertEquals(
            ScraperJsonBody.HTML_INSTEAD_OF_JSON_MESSAGE,
            result.exceptionOrNull()?.message,
        )
    }

    @Test
    fun syncSkipsQueryOnlySourceWithoutMakingAnEmptySearch() {
        val config = ScraperConfigEntity(
            name = "Query only",
            configJson = syncContract(server.url("/").toString().trimEnd('/'), browse = false),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking { testEngine().sync(config) }

        assertTrue(result.isSuccess)
        assertFalse(result.getOrThrow().attempted)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun syncUsesQuerylessBrowseEndpoint() {
        server.enqueue(okResponse())
        val config = ScraperConfigEntity(
            name = "Browse source",
            configJson = syncContract(server.url("/").toString().trimEnd('/'), browse = true),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking { testEngine().sync(config) }

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().attempted)
        assertEquals(1, server.requestCount)
        assertEquals("/new", server.takeRequest().path)
    }

    @Test
    fun syncPropagatesBrowseEndpointFailure() {
        server.enqueue(MockResponse().setResponseCode(500).setBody("server error"))
        val config = ScraperConfigEntity(
            name = "Broken browse source",
            configJson = syncContract(server.url("/").toString().trimEnd('/'), browse = true),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking { testEngine().sync(config) }

        assertFalse(result.isSuccess)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun syncFallsBackWhenNewReleasesRequiresQuery() {
        server.enqueue(okResponse())
        val config = ScraperConfigEntity(
            name = "Fallback browse source",
            configJson = queryNewReleasesWithTrendingContract(server.url("/").toString().trimEnd('/')),
            sourceType = ScraperSourceType.PASTED_JSON,
        )

        val result = kotlinx.coroutines.runBlocking { testEngine().sync(config) }

        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().attempted)
        assertEquals("/trending", server.takeRequest().path)
    }

    private fun syncContract(baseUrl: String, browse: Boolean): String =
        """
        {
          "name": "Sync fixture",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "path": "/search",
              "params": {"q": "{query}"},
              "responseMapping": {"itemsPath": "$.results", "titlePath": "$.title", "authorPath": "$.author"}
            }${if (browse) "," else ""}
            ${if (browse) "\"newReleases\": {\"path\": \"/new\", \"responseMapping\": {\"itemsPath\": \"$.results\", \"titlePath\": \"$.title\", \"authorPath\": \"$.author\"}}" else ""}
          }
        }
        """.trimIndent()

    private fun queryNewReleasesWithTrendingContract(baseUrl: String): String =
        """
        {
          "name": "Fallback fixture",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {"path": "/search", "params": {"q": "{query}"}, "responseMapping": {"itemsPath": "$.results", "titlePath": "$.title", "authorPath": "$.author"}},
            "newReleases": {"path": "/new?q={query}", "responseMapping": {"itemsPath": "$.results", "titlePath": "$.title", "authorPath": "$.author"}},
            "trending": {"path": "/trending", "responseMapping": {"itemsPath": "$.results", "titlePath": "$.title", "authorPath": "$.author"}}
          }
        }
        """.trimIndent()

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

    private fun audiobookBayPostConfig(baseUrl: String): String =
        """
        {
          "name": "AudiobookBay",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "POST",
              "path": "/abb/api/search",
              "headers": {
                "Accept": "application/json",
                "Content-Type": "application/json"
              },
              "body": "{\"title\":\"{query}\",\"author\":\"\",\"limit\":20}",
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.infoHash",
                "mediaUrlPath": "$.infoHash",
                "formatPath": "$.format",
                "fileSizePath": "$.sizeBytes",
                "debridCachePath": "$.debridCache",
                "mediaTypeValue": "audiobook"
              }
            }
          }
        }
        """.trimIndent()

    private fun titleAuthorPostConfig(baseUrl: String): String =
        """
        {
          "name": "Title Author Source",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "POST",
              "path": "/search",
              "headers": {
                "Content-Type": "application/json"
              },
              "body": "{\"title\":\"{TITLE}\",\"author\":\"{AUTHOR}\",\"limit\":20}",
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.id",
                "mediaUrlPath": "$.url",
                "formatPath": "$.format",
                "mediaTypeValue": "audiobook"
              }
            }
          }
        }
        """.trimIndent()

    private fun titleAuthorGetConfig(baseUrl: String): String =
        """
        {
          "name": "Title Author Query Source",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "GET",
              "path": "/search?title={TITLE}&author={AUTHOR}&type=audiobook",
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

    private fun paginatedGetConfig(baseUrl: String, paginationJson: String): String =
        """
        {
          "name": "Paginated Source",
          "version": "1.0.0",
          "baseUrl": "$baseUrl",
          "endpoints": {
            "search": {
              "method": "GET",
              "path": "/search",
              "params": {
                "q": "{query}"
              },
              "responseMapping": {
                "itemsPath": "$.results",
                "titlePath": "$.title",
                "authorPath": "$.author",
                "idPath": "$.id",
                "mediaUrlPath": "$.url",
                "formatPath": "$.format"
              },
              "pagination": $paginationJson
            }
          }
        }
        """.trimIndent()

    private fun resultsResponse(id: String, title: String): MockResponse =
        MockResponse()
            .setResponseCode(200)
            .setBody(
                """
                {
                  "results": [
                    {
                      "id": "$id",
                      "title": "$title",
                      "author": "Tester",
                      "url": "https://example.com/$id.epub",
                      "format": "epub"
                    }
                  ]
                }
                """.trimIndent(),
            )

    private fun twoResultsResponse(): MockResponse =
        MockResponse()
            .setResponseCode(200)
            .setBody(
                """
                {
                  "results": [
                    {
                      "id": "one",
                      "title": "One",
                      "author": "Tester",
                      "url": "https://example.com/one.epub",
                      "format": "epub"
                    },
                    {
                      "id": "two",
                      "title": "Two",
                      "author": "Tester",
                      "url": "https://example.com/two.epub",
                      "format": "epub"
                    }
                  ]
                }
                """.trimIndent(),
            )

    private fun emptyResultsResponse(): MockResponse =
        MockResponse()
            .setResponseCode(200)
            .setBody("""{"results":[]}""")

    private fun cursorResultsResponse(id: String, title: String, nextCursor: String?): MockResponse {
        val nextJson = nextCursor?.let { "\"$it\"" } ?: "null"
        return MockResponse()
            .setResponseCode(200)
            .setBody(
                """
                {
                  "results": [
                    {
                      "id": "$id",
                      "title": "$title",
                      "author": "Tester",
                      "url": "https://example.com/$id.epub",
                      "format": "epub"
                    }
                  ],
                  "next": $nextJson
                }
                """.trimIndent(),
            )
    }
}
