package com.forgeandfable.data.remote

import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Offline or a server error must reach Discover as a failure. An empty
 * success showed "No results found" and passed sample rows off as Popular.
 */
class CatalogueOfflineTest {

    private val offline = client { throw IOException("Unable to resolve host") }
    private val serverError = client { chain ->
        Response.Builder()
            .request(chain.request())
            .protocol(Protocol.HTTP_1_1)
            .code(503)
            .message("Service Unavailable")
            .body("".toResponseBody("text/plain".toMediaType()))
            .build()
    }

    @Test
    fun audibleSearchFailsWhenOffline() = runBlocking {
        assertTrue(AudibleApi(offline).search("dune").isFailure)
    }

    @Test
    fun audibleFeedsFailOnServerError() = runBlocking {
        val api = AudibleApi(serverError)
        assertTrue(api.search("dune").isFailure)
        assertTrue(api.fetchTrending().isFailure)
    }

    @Test
    fun googleBooksSearchFailsWhenOffline() = runBlocking {
        assertTrue(GoogleBooksApi(offline).search("dune").isFailure)
    }

    @Test
    fun openLibrarySearchFailsWhenOffline() = runBlocking {
        assertTrue(OpenLibraryApi(offline).search("dune").isFailure)
    }

    private fun client(respond: (Interceptor.Chain) -> Response): OkHttpClient =
        OkHttpClient.Builder().addInterceptor(Interceptor { chain -> respond(chain) }).build()
}
