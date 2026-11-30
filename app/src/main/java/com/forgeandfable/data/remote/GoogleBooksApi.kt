package com.forgeandfable.data.remote

import com.forgeandfable.data.remote.model.GoogleBookItem
import com.forgeandfable.data.remote.model.GoogleBooksResponse
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * OkHttp-based client for the public Google Books volumes API.
 *
 * Endpoint used:
 *   - https://www.googleapis.com/books/v1/volumes?q=...&printType=books&orderBy=relevance
 *
 * No API key required for this lightweight metadata lookup.
 */
class GoogleBooksApi(
    private val httpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val BASE_URL = "https://www.googleapis.com/books/v1/volumes"
    }

    suspend fun search(query: String, maxResults: Int = 20): Result<List<GoogleBookItem>> = runCatching {
        val params = mapOf(
            "q" to query,
            "printType" to "books",
            "maxResults" to maxResults.coerceIn(1, 40).toString(),
            "orderBy" to "relevance",
        )
        val queryString = params.entries.joinToString("&") {
            "${it.key}=${it.value.encodeUrl()}"
        }
        // No body means the request failed; an empty list would read as "no results".
        val body = httpGet("$BASE_URL?$queryString") ?: throw IOException("the catalogue didn't respond")
        json.decodeFromString<GoogleBooksResponse>(body).items.orEmpty()
    }

    private suspend fun httpGet(url: String): String? = suspendCoroutine { continuation ->
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ForgeAndFable/1.0")
            .get()
            .build()

        httpClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use {
                    continuation.resume(response.body?.string().takeIf { response.isSuccessful })
                }
            }

            override fun onFailure(call: okhttp3.Call, e: IOException) {
                continuation.resume(null)
            }
        })
    }

    private fun String.encodeUrl(): String =
        java.net.URLEncoder.encode(this, "UTF-8")
}
