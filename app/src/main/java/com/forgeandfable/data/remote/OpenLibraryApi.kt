package com.forgeandfable.data.remote

import com.forgeandfable.data.remote.model.OpenLibrarySearchResponse
import com.forgeandfable.data.remote.model.OpenLibrarySearchResult
import com.forgeandfable.data.remote.model.OpenLibrarySubjectResponse
import com.forgeandfable.data.remote.model.OpenLibraryWorksResponse
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * OkHttp-based client for the Open Library public API.
 *
 * Endpoints used:
 *   - SEARCH:  https://openlibrary.org/search.json?q=...&author=...
 *   - WORKS:   https://openlibrary.org/{workKey}.json
 *   - COVERS:  https://covers.openlibrary.org/b/OLID/{olid}-L.jpg
 *              https://covers.openlibrary.org/b/id/{coverId}-L.jpg
 *
 * No authentication required. Generous rate limits.
 */
class OpenLibraryApi(
    private val httpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val BASE_URL = "https://openlibrary.org"
        private const val COVERS_URL = "https://covers.openlibrary.org"
        private const val TIMEOUT_MS = 10_000L
    }

    /**
     * Search Open Library for books by broad query and optionally author.
     * Optional [sort] (e.g. "trending", "new") and [limit] map to search.json params.
     */
    suspend fun search(
        query: String,
        author: String? = null,
        sort: String? = null,
        limit: Int? = null,
    ): Result<List<OpenLibrarySearchResult>> = runCatching {
        val params = mutableMapOf(
            "q" to query,
            "lang" to "en",
            "fields" to listOf(
                "key",
                "title",
                "author_name",
                "first_publish_year",
                "cover_edition_key",
                "edition_key",
                "cover_i",
                "isbn",
                "language",
                "publisher",
                "subject_key",
                "ia",
                "has_fulltext",
                "public_scan_b",
                "lending_identifier_s",
                "edition_count",
                "ebook_count_i",
            ).joinToString(","),
        )
        if (!author.isNullOrBlank()) params["author"] = author
        if (!sort.isNullOrBlank()) params["sort"] = sort
        if (limit != null) params["limit"] = limit.coerceIn(1, 100).toString()

        val queryString = params.entries.joinToString("&") {
            "${it.key}=${it.value.encodeUrl()}"
        }
        val url = "$BASE_URL/search.json?$queryString"
        // No body means the request failed; an empty list would read as "no results".
        val body = httpGet(url) ?: throw IOException("the catalogue didn't respond")

        val response = json.decodeFromString<OpenLibrarySearchResponse>(body)
        if (response.docs.isNullOrEmpty()) return@runCatching emptyList()

        response.docs.mapNotNull { doc ->
            val coverUrl = when {
                !doc.coverEditionKey.isNullOrBlank() ->
                    "$COVERS_URL/b/OLID/${doc.coverEditionKey}-L.jpg"
                doc.coverI != null && doc.coverI > 0 ->
                    "$COVERS_URL/b/id/${doc.coverI}-L.jpg"
                else -> null
            }

            val authorStr = doc.authorName
                ?.filter { it.isNotBlank() }
                ?.joinToString(", ")
            val publishedYear = doc.firstPublishYear?.toString()
            val isbnStr = doc.isbn?.firstOrNull { it.length >= 10 }

            OpenLibrarySearchResult(
                title = doc.title,
                author = authorStr,
                publishedYear = publishedYear,
                coverUrl = coverUrl,
                editionKey = doc.coverEditionKey ?: doc.editionKey?.firstOrNull { it.isNotBlank() },
                workKey = doc.key,
                isbn = isbnStr,
                publisher = doc.publisher?.firstOrNull(),
                description = null, // Fetched separately if needed
                languages = doc.language.orEmpty().filter { it.isNotBlank() },
                subjects = (doc.subjectKey ?: doc.subject).orEmpty().filter { it.isNotBlank() },
                internetArchiveIds = doc.ia.orEmpty().filter { it.isNotBlank() },
                hasFullText = doc.hasFullText == true,
                publicScan = doc.publicScan == true,
                lendingIdentifier = doc.lendingIdentifier,
                editionCount = doc.editionCount ?: 0,
                ebookCount = doc.ebookCount ?: 0,
            )
        }
    }

    /**
     * Fetch the works page for a given work key to get the description.
     * e.g. key = "/works/OL123456W"
     */
    suspend fun fetchDescription(workKey: String): String? {
        if (workKey.isBlank()) return null
        val url = "$BASE_URL${workKey}.json"
        val body = httpGet(url) ?: return null

        val response = json.decodeFromString<OpenLibraryWorksResponse>(body)
        return when {
            response.description?.value != null -> response.description.value
            else -> null
        }
    }

    suspend fun browseSubject(
        subject: String,
        limit: Int,
        offset: Int,
    ): Result<OpenLibrarySubjectResponse> = runCatching {
        val subjectSlug = subject.trim()
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
        require(subjectSlug.isNotBlank()) { "Subject is required" }
        val safeLimit = limit.coerceIn(1, 100)
        val safeOffset = offset.coerceAtLeast(0)
        val url = "$BASE_URL/subjects/${subjectSlug.encodeUrl()}.json?limit=$safeLimit&offset=$safeOffset"
        val body = httpGet(url) ?: error("Open Library subject request failed")
        json.decodeFromString<OpenLibrarySubjectResponse>(body)
    }

    // ── HTTP helpers ───────────────────────────────────────────────

    private suspend fun httpGet(url: String): String? = suspendCoroutine { continuation ->
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ForgeAndFable/1.0")
            .get()
            .build()

        httpClient.newCall(request).enqueue(object : okhttp3.Callback {
            override fun onResponse(call: okhttp3.Call, response: okhttp3.Response) {
                response.use {
                    if (response.isSuccessful) {
                        continuation.resume(response.body?.string())
                    } else {
                        continuation.resume(null)
                    }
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
