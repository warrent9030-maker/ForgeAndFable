package com.forgeandfable.data.repository

import com.forgeandfable.data.remote.OpenLibraryApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.concurrent.Executors

/** WAR-46: ranking a large Open Library result set blocked the main thread. */
class OpenLibraryRankingOffMainTest {

    @Test
    fun searchScoresEachResultOnceOnTheRankingDispatcherAndKeepsTheExactTitleFirst() = runBlocking {
        val resultCount = 300
        Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { dispatcher ->
            val rankingThread = withContext(dispatcher) { Thread.currentThread() }
            val scoreCalls = mutableMapOf<String, Int>()
            val api = OpenLibraryApi(clientReturning(searchJson(resultCount)))
            val repository = OpenLibraryRepository(api, dispatcher) { result, query, dominantAuthors ->
                assertSame("scoring must run on the ranking dispatcher", rankingThread, Thread.currentThread())
                scoreCalls.merge(result.openLibrarySourceId(), 1, Int::plus)
                openLibraryQualityScore(result, query, dominantAuthors)
            }

            val items = repository.search("pride and prejudice").getOrThrow()

            assertEquals(resultCount, items.size)
            assertEquals("Pride and Prejudice", items.first().title)
            for (i in 1..resultCount) {
                val id = "OL${i}W"
                assertEquals("score calls for $id", 1, scoreCalls.getOrDefault(id, 0))
            }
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
        val title = if (i == count / 2) "Pride and Prejudice" else "Pride and Prejudice: Study Guide $i"
        val author = if (i % 3 == 0) "Jane Austen" else "Editor $i"
        """{"title":"$title","author_name":["$author"],"key":"/works/OL${i}W","language":["eng"],"edition_count":${i % 40}}"""
    }
}
