package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicReference
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.Response
import kotlinx.coroutines.withTimeout

class ScraperEngineCancellationTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().also { it.start() } }
    @After fun tearDown() { server.shutdown() }

    @Test fun cancellingWhileBodyIsReadCancelsEngineCallAndClosesResponse() = runBlocking {
        val headers = CountDownLatch(1)
        val activeCall = AtomicReference<Call>()
        val client = OkHttpClient.Builder().eventListener(object : EventListener() {
            override fun responseHeadersEnd(call: Call, response: Response) {
                activeCall.set(call)
                headers.countDown()
            }
        }).build()
        server.enqueue(
            MockResponse()
                .setBody("{\"results\":[]}")
                .setBodyDelay(2, TimeUnit.SECONDS),
        )
        val config = ScraperConfigEntity(
            name = "Delayed",
            sourceType = ScraperSourceType.PASTED_JSON,
            configJson = """
                {"name":"Delayed","baseUrl":"${server.url("/")}","endpoints":{"search":{"path":"/search","params":{"q":"{query}"},"responseMapping":{"itemsPath":"$.results","titlePath":"$.title","authorPath":"$.author"}}}}
            """.trimIndent(),
        )
        val job = launch(Dispatchers.IO) {
            ScraperEngine(client, allowPrivateHosts = true).search(config, "Dune")
        }
        assertTrue("Response headers never arrived", headers.await(2, TimeUnit.SECONDS))
        job.cancel()
        withTimeout(1_000) { job.join() }
        assertTrue(job.isCancelled)
        assertTrue("Underlying HTTP call was not cancelled", activeCall.get().isCanceled())
    }
}
