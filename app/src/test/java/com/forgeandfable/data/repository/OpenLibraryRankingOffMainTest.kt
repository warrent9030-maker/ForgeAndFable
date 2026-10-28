package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.OpenLibraryApi
import com.forgeandfable.data.remote.model.OpenLibrarySearchResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.CoroutineContext
import org.junit.Test

/** WAR-46: ranking a large Open Library result set blocked the main thread. */
class OpenLibraryRankingOffMainTest {

    @Test
    fun searchRanksOnTheRankingDispatcherNotTheCaller() = runBlocking {
        val dispatcher = CountingDispatcher()
        val repository = OpenLibraryRepository(OpenLibraryApi(clientReturning(searchJson(120))), dispatcher)

        val items = repository.search("pride and prejudice").getOrThrow()

        assertEquals(120, items.size)
        assertTrue("ranking never moved to the ranking dispatcher", dispatcher.dispatches.get() > 0)
    }

    @Test
    fun rankingAPageOfResultsIsQuickAndKeepsTheExactTitleFirst() {
        val results = (1..300).map { i ->
            OpenLibrarySearchResult(
                title = if (i == 150) "Pride and Prejudice" else "Pride and Prejudice: Study Guide $i",
                author = if (i % 3 == 0) "Jane Austen" else "Editor $i",
                workKey = "/works/OL${i}W",
                editionCount = i % 40,
                languages = listOf("eng"),
            )
        }
        rankOpenLibraryResultsForSearch("pride and prejudice", results) // warm up

        val started = System.nanoTime()
        val ranked = rankOpenLibraryResultsForSearch("pride and prejudice", results)
        val elapsedMs = (System.nanoTime() - started) / 1_000_000

        assertEquals("Pride and Prejudice", ranked.first().title)
        assertEquals(300, ranked.size)
        // Scoring inside the comparator took about 800ms here (150ms once each
        // score is computed once), and several times that on a phone.
        assertTrue("ranking 300 results took ${elapsedMs}ms", elapsedMs < 500)
    }

    private class CountingDispatcher : CoroutineDispatcher() {
        val dispatches = AtomicInteger()
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            dispatches.incrementAndGet()
            Dispatchers.Default.dispatch(context, block)
        }
    }

    private fun clientReturning(body: String) = OkHttpClient.Builder()
        .addInterceptor(
            Interceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            },
        )
        .build()

    private fun searchJson(count: Int): String = (1..count).joinToString(
        prefix = """{"numFound":$count,"docs":[""",
        postfix = "]}",
    ) { i ->
        """{"title":"Pride and Prejudice $i","author_name":["Jane Austen"],"key":"/works/OL${i}W","language":["eng"],"edition_count":$i}"""
    }
}
