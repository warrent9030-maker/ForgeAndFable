package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.scraper.ScraperEngine
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SourceSearchCoordinatorTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    @Test fun exactHitUsesOneRequest() = runBlocking {
        server.enqueue(results("exact", "Dune", "Frank Herbert", "audiobook"))
        val result = coordinator().search(config(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        assertTrue(result!!.isSuccess)
        assertFalse(result.getOrThrow().usedFallback)
        assertEquals(1, server.requestCount)
    }

    @Test fun emptyExactUsesTitleFallbackOnce() = runBlocking {
        server.enqueue(empty())
        server.enqueue(results("broad", "Dune", "Someone Else", "audiobook"))
        val result = coordinator().search(config(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        assertTrue(result!!.isSuccess)
        assertTrue(result.getOrThrow().usedFallback)
        assertEquals(2, server.requestCount)
        assertTrue(server.takeRequest().path.orEmpty().contains("Dune%20Frank%20Herbert"))
    }

    @Test fun wrongMediaExactUsesFallbackButWrongMediaFallbackStaysInResultsForFiltering() = runBlocking {
        server.enqueue(results("wrong", "Dune", "Frank Herbert", "ebook"))
        server.enqueue(results("wrong2", "Dune", "Frank Herbert", "ebook"))
        val result = coordinator().search(config(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        assertTrue(result!!.isSuccess)
        assertTrue(result.getOrThrow().usedFallback)
        assertEquals(2, server.requestCount)
        assertTrue(result.getOrThrow().items.all { it.mediaType != MediaType.AUDIOBOOK })
    }

    @Test fun authorizationFailureDoesNotFallback() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("unauthorized"))
        val result = coordinator().search(config(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        assertTrue(result!!.isFailure)
        assertEquals(1, server.requestCount)
    }

    @Test fun providerFailuresDoNotFallback() = runBlocking {
        listOf(403, 429, 503).forEach { code ->
            server.enqueue(MockResponse().setResponseCode(code).setBody("failure"))
            val result = coordinator().search(config(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
            assertTrue(result!!.isFailure)
        }
        assertEquals(3, server.requestCount)
    }

    @Test fun deadlineCancelsBeforeSecondRequest() = runBlocking {
        server.enqueue(MockResponse().setBodyDelay(500, java.util.concurrent.TimeUnit.MILLISECONDS).setBody(emptyJson()))
        val result = SourceSearchCoordinator(engine(), deadlineMs = 40)
            .search(config(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        assertNull(result)
        assertEquals(1, server.requestCount)
    }

    @Test fun cancellationCancelsInFlightCall() = runBlocking {
        server.enqueue(MockResponse().setHeadersDelay(500, java.util.concurrent.TimeUnit.MILLISECONDS).setBody(emptyJson()))
        val job = launch(Dispatchers.IO) {
            coordinator().search(config(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        }
        server.takeRequest()
        job.cancel()
        job.join()
        assertTrue(job.isCancelled)
    }

    @Test fun identicalTitleOnlyQueryDoesNotRepeat() = runBlocking {
        server.enqueue(empty())
        val result = coordinator().search(config(), "Dune", "", MediaType.AUDIOBOOK)
        assertTrue(result!!.isSuccess)
        assertFalse(result.getOrThrow().usedFallback)
        assertEquals(1, server.requestCount)
    }

    @Test fun paginatedSourceStillUsesAtMostTwoHttpRequests() = runBlocking {
        server.enqueue(empty())
        server.enqueue(results("broad", "Dune", "Other", "audiobook"))
        server.enqueue(results("extra", "Dune", "Other", "audiobook"))
        val result = coordinator().search(paginatedConfig(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        assertTrue(result!!.isSuccess)
        assertTrue(result.getOrThrow().usedFallback)
        assertEquals(2, server.requestCount)
    }

    @Test fun titleAuthorSourceGetsTheBareTitleAndNoRepeatRequest() = runBlocking {
        server.enqueue(empty())
        val result = coordinator().search(titleAuthorConfig(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK)
        assertTrue(result!!.isSuccess)
        assertFalse(result.getOrThrow().usedFallback)
        assertEquals(1, server.requestCount)
        assertEquals("""{"title":"Dune","author":""}""", server.takeRequest().body.readUtf8())
    }

    @Test fun editedQueryFillsTheTitleAsTypedThenFallsBackToTheBookTitle() = runBlocking {
        server.enqueue(empty())
        server.enqueue(results("broad", "Dune", "Frank Herbert", "audiobook"))
        val result = coordinator().search(
            titleAuthorConfig(), "Dune", "Frank Herbert", MediaType.AUDIOBOOK, queryOverride = "Dune unabridged",
        )
        assertTrue(result!!.isSuccess)
        assertTrue(result.getOrThrow().usedFallback)
        assertEquals("""{"title":"Dune unabridged","author":""}""", server.takeRequest().body.readUtf8())
        assertEquals("""{"title":"Dune","author":""}""", server.takeRequest().body.readUtf8())
    }

    @Test fun searchUsesQueryTextOnlyForFreeTextSources() {
        assertTrue(engine().searchUsesQueryText(config()))
        assertFalse(engine().searchUsesQueryText(titleAuthorConfig()))
    }

    private fun titleAuthorConfig() = ScraperConfigEntity(
        name = "Title Author",
        sourceType = com.forgeandfable.domain.model.ScraperSourceType.PASTED_JSON,
        configJson = """
            {"name":"Title Author","baseUrl":"${server.url("/")}","endpoints":{"search":{"method":"POST","path":"/search","headers":{"Content-Type":"application/json"},"body":"{\"title\":\"{TITLE}\",\"author\":\"{AUTHOR}\"}","responseMapping":{"itemsPath":"$.results","titlePath":"$.title","authorPath":"$.author","idPath":"$.id","mediaUrlPath":"$.url","formatPath":"$.format","mediaTypePath":"$.mediaType"}}}}
        """.trimIndent(),
    )
    private fun coordinator() = SourceSearchCoordinator(engine(), deadlineMs = 2_000)
    private fun engine() = ScraperEngine(OkHttpClient(), allowPrivateHosts = true)
    private fun config() = ScraperConfigEntity(name = "Test", configJson = configJson(), sourceType = com.forgeandfable.domain.model.ScraperSourceType.PASTED_JSON)
    private fun configJson() = """
        {"name":"Test","baseUrl":"${server.url("/")}","endpoints":{"search":{"path":"/search","params":{"q":"{query}"},"responseMapping":{"itemsPath":"$.results","titlePath":"$.title","authorPath":"$.author","idPath":"$.id","mediaUrlPath":"$.url","formatPath":"$.format","mediaTypePath":"$.mediaType"}}}}
    """.trimIndent()
    private fun paginatedConfig() = ScraperConfigEntity(
        name = "Paginated",
        sourceType = com.forgeandfable.domain.model.ScraperSourceType.PASTED_JSON,
        configJson = """
            {"name":"Paginated","baseUrl":"${server.url("/")}","endpoints":{"search":{"path":"/search","params":{"q":"{query}"},"pagination":{"strategy":"page","paramName":"page","maxPages":3},"responseMapping":{"itemsPath":"$.results","titlePath":"$.title","authorPath":"$.author","idPath":"$.id","mediaUrlPath":"$.url","formatPath":"$.format","mediaTypePath":"$.mediaType"}}}}
        """.trimIndent(),
    )
    private fun empty() = MockResponse().setBody(emptyJson())
    private fun emptyJson() = "{\"results\":[]}"
    private fun results(id: String, title: String, author: String, type: String) = MockResponse().setBody("""{"results":[{"id":"$id","title":"$title","author":"$author","url":"https://example.com/$id.mp3","format":"mp3","mediaType":"$type"}]}""")
}
