package com.forgeandfable.data.remote

import com.forgeandfable.data.remote.model.AudibleCatalogResponse
import com.forgeandfable.data.remote.model.AudibleCatalogProduct
import com.forgeandfable.data.remote.model.AudibleSearchResult
import com.forgeandfable.data.remote.model.AudnexusAuthorResponse
import com.forgeandfable.data.remote.model.AudnexusAuthorSearchItem
import com.forgeandfable.data.remote.model.AudnexusBookResponse
import com.forgeandfable.data.remote.model.AudnexusChaptersResponse
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * OkHttp-based client for Audnexus (api.audnex.us) and the Audible
 * public catalog API (api.audible.{tld}).
 *
 * Mirrors the strategy used by Audiobookshelf:
 *   1. Search Audible's catalog by title/author to get ASINs.
 *   2. Enrich each ASIN via Audnexus for full metadata.
 *   3. Rate-limit Audnexus calls to ~1 req / 150 ms.
 */
class AudibleApi(
    private val httpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    companion object {
        private const val AUDNEXUS_BASE = "https://api.audnex.us"
        private const val REQUEST_TIMEOUT_MS = 10_000L
        private const val RATE_LIMIT_MS = 150L

        // Region → Audible TLD mapping
        private val REGION_TLD = mapOf(
            "us" to ".com",
            "ca" to ".ca",
            "uk" to ".co.uk",
            "au" to ".com.au",
            "fr" to ".fr",
            "de" to ".de",
            "jp" to ".co.jp",
            "it" to ".it",
            "in" to ".in",
            "es" to ".es",
        )

        /**
         * Validate a potential ASIN — 10 chars, alphanumeric.
         */
        fun isValidASIN(value: String): Boolean {
            return value.length == 10 && value.all { it.isLetterOrDigit() }
        }

        private fun String.encodeUrl(): String {
            return java.net.URLEncoder.encode(this, "UTF-8")
        }
    }

    // ── Public API ─────────────────────────────────────────────────

    /**
     * Search for books by title and (optionally) author.
     *
     * 1. If [query] looks like an ASIN, try a direct Audnexus lookup.
     * 2. Otherwise, search the Audible catalog API → get ASINs → enrich via Audnexus.
     */
    suspend fun search(
        query: String,
        author: String? = null,
        region: String = "us",
    ): Result<List<AudibleSearchResult>> = runCatching {
        val results = mutableListOf<AudibleSearchResult>()

        // If the query itself is an ASIN, try direct lookup
        if (isValidASIN(query)) {
            val book = fetchBookByAsin(query, region)
            if (book != null) results.add(book)
            return@runCatching results
        }

        fetchCatalogResults(
            sortBy = "Relevance",
            limit = 12,
            region = region,
            keywords = listOfNotNull(query, author).joinToString(" "),
        )
    }

    /**
     * Fetch a single book by ASIN via Audnexus.
     */
    suspend fun fetchBookByAsin(
        asin: String,
        region: String = "us",
    ): AudibleSearchResult? {
        if (!isValidASIN(asin)) return null

        val url = "$AUDNEXUS_BASE/books/${asin.uppercase()}?region=$region"
        val body = httpGet(url) ?: return null

        val response = json.decodeFromString<AudnexusBookResponse>(body)
        return mapToSearchResult(response)
    }

    /**
     * Search for an author by name.
     */
    suspend fun searchAuthor(
        name: String,
        region: String = "us",
    ): Result<List<AudnexusAuthorSearchItem>> = runCatching {
        val url = "$AUDNEXUS_BASE/authors?name=${name.encodeUrl()}&region=$region"
        val body = httpGet(url) ?: return@runCatching emptyList()
        json.decodeFromString<List<AudnexusAuthorSearchItem>>(body)
    }

    /**
     * Fetch author details by ASIN.
     */
    suspend fun fetchAuthorByAsin(
        asin: String,
        region: String = "us",
    ): AudnexusAuthorResponse? {
        if (!isValidASIN(asin)) return null

        val url = "$AUDNEXUS_BASE/authors/${asin.uppercase()}?region=$region"
        val body = httpGet(url) ?: return null
        return json.decodeFromString<AudnexusAuthorResponse>(body)
    }

    /**
     * Fetch chapters for a book by ASIN.
     */
    suspend fun fetchChapters(
        asin: String,
        region: String = "us",
    ): AudnexusChaptersResponse? {
        if (!isValidASIN(asin)) return null

        val url = "$AUDNEXUS_BASE/books/${asin.uppercase()}/chapters?region=$region"
        val body = httpGet(url) ?: return null
        return json.decodeFromString<AudnexusChaptersResponse>(body)
    }

    // ── Popular / New Releases ─────────────────────────────────────

    /**
     * Fetch popular audiobooks from Audible's best-seller catalog sort.
     * Optional [genre] scopes results; omit for a clean global BestSellers feed.
     */
    suspend fun fetchTrending(
        limit: Int = 10,
        region: String = "us",
        genre: String? = null,
    ): Result<List<AudibleSearchResult>> = runCatching {
        fetchCatalogResults(
            sortBy = "BestSellers",
            limit = limit,
            region = region,
            keywords = genre?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * Fetch new release audiobooks (sorted by newest ReleaseDate).
     * Optional [genre] scopes results; omit for a clean global new-releases feed.
     */
    suspend fun fetchNewReleases(
        limit: Int = 10,
        region: String = "us",
        genre: String? = null,
    ): Result<List<AudibleSearchResult>> = runCatching {
        fetchCatalogResults(
            sortBy = "-ReleaseDate",
            limit = limit,
            region = region,
            keywords = genre?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    /**
     * Fetch highly rated audiobooks (Audible AvgRating sort).
     */
    suspend fun fetchHighlyRated(
        limit: Int = 10,
        region: String = "us",
        genre: String? = null,
    ): Result<List<AudibleSearchResult>> = runCatching {
        fetchCatalogResults(
            sortBy = "AvgRating",
            limit = limit,
            region = region,
            keywords = genre?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    // ── Internal helpers ───────────────────────────────────────────

    /**
     * Fetch ASINs from the Audible catalog with a given sort order.
     */
    private suspend fun fetchCatalogProducts(
        sortBy: String,
        limit: Int,
        region: String,
        keywords: String? = null,
        categoryLadder: String? = null,
    ): List<String> {
        val url = if (categoryLadder.isNullOrBlank()) {
            buildAudibleCatalogUrl(
                sortBy = sortBy,
                limit = limit,
                region = region,
                keywords = keywords,
                responseGroups = "product_attrs",
            )
        } else {
            val tld = REGION_TLD[region] ?: ".com"
            val params = mutableMapOf(
                "num_results" to limit.coerceIn(1, 50).toString(),
                "products_sort_by" to sortBy,
                "category_ladder" to categoryLadder,
            )
            if (!keywords.isNullOrBlank()) params["keywords"] = keywords.trim()
            val queryString = params.entries.joinToString("&") { "${it.key}=${it.value.encodeUrl()}" }
            "https://api.audible$tld/1.0/catalog/products?$queryString"
        }

        val body = httpGet(url) ?: return emptyList()
        val response = json.decodeFromString<AudibleCatalogResponse>(body)
        return response.products?.map { it.asin }?.filter { isValidASIN(it) } ?: emptyList()
    }

    /**
     * Fetch rich product rows directly from Audible for fast browse feeds.
     */
    private suspend fun fetchCatalogResults(
        sortBy: String,
        limit: Int,
        region: String,
        keywords: String? = null,
    ): List<AudibleSearchResult> {
        val url = buildAudibleCatalogUrl(
            sortBy = sortBy,
            limit = limit,
            region = region,
            keywords = keywords,
        )

        // A dropped connection or an HTTP error is a failure, not an empty
        // catalogue; returning no rows here read as "No results found" offline.
        val body = httpGet(url) ?: throw IOException("the catalogue didn't respond")
        val response = json.decodeFromString<AudibleCatalogResponse>(body)
        return response.products
            ?.filter { isValidASIN(it.asin) && !it.title.isNullOrBlank() }
            ?.map { it.toSearchResult() }
            ?: emptyList()
    }

    /**
     * Search the Audible public catalog for ASINs matching [title].
     */
    private suspend fun searchAudibleCatalog(
        title: String,
        author: String?,
        region: String,
    ): List<String> {
        val tld = REGION_TLD[region] ?: ".com"
        val params = mutableMapOf(
            "num_results" to "8",
            "products_sort_by" to "Relevance",
            "title" to title,
        )
        if (!author.isNullOrBlank()) {
            params["author"] = author
        }
        val queryString = params.entries.joinToString("&") { "${it.key}=${it.value.encodeUrl()}" }
        val url = "https://api.audible$tld/1.0/catalog/products?$queryString"

        val body = httpGet(url) ?: return emptyList()
        val response = json.decodeFromString<AudibleCatalogResponse>(body)
        return response.products?.map { it.asin }?.filter { isValidASIN(it) } ?: emptyList()
    }

    /**
     * Enrich a list of ASINs via Audnexus, with rate limiting.
     */
    private suspend fun enrichAsins(asins: List<String>, region: String): List<AudibleSearchResult> {
        val results = mutableListOf<AudibleSearchResult>()
        for ((i, asin) in asins.withIndex()) {
            if (i > 0) kotlinx.coroutines.delay(RATE_LIMIT_MS)
            val book = fetchBookByAsin(asin, region)
            if (book != null) results.add(book)
        }
        return results
    }

    private fun mapToSearchResult(response: AudnexusBookResponse): AudibleSearchResult {
        val author = response.authors
            ?.map { it.name }
            ?.filter { it.isNotBlank() }
            ?.joinToString(", ")
        val narrator = response.narrators
            ?.map { it.name }
            ?.filter { it.isNotBlank() }
            ?.joinToString(", ")
        val genres = response.genres
            ?.filter { it.name.isNotBlank() }
            ?.map { it.name }

        val publishedYear = response.releaseDate
            ?.takeIf { it.length >= 4 }
            ?.substring(0, 4)

        val seriesName = response.seriesPrimary?.name
            ?: response.seriesSecondary?.name
        val seriesPosition = response.seriesPrimary?.position
            ?: response.seriesSecondary?.position

        return AudibleSearchResult(
            asin = response.asin,
            title = response.title,
            subtitle = response.subtitle,
            author = author,
            narrator = narrator,
            description = AudibleDescriptionPolicy.displayableSynopsis(response.summary.orEmpty()),
            coverUrl = response.image,
            durationMin = response.runtimeLengthMin,
            language = response.language,
            isbn = response.isbn,
            seriesName = seriesName,
            seriesPosition = seriesPosition,
            genres = genres,
            publisher = response.publisherName,
            publishedYear = publishedYear,
        )
    }

    private fun AudibleCatalogProduct.toSearchResult(): AudibleSearchResult {
        val author = authors
            ?.map { it.name }
            ?.filter { it.isNotBlank() }
            ?.joinToString(", ")
        val narrator = narrators
            ?.map { it.name }
            ?.filter { it.isNotBlank() }
            ?.joinToString(", ")
        val publishedYear = (releaseDate ?: publicationDatetime)
            ?.takeIf { it.length >= 4 }
            ?.substring(0, 4)

        return AudibleSearchResult(
            asin = asin,
            title = title.orEmpty(),
            subtitle = subtitle,
            author = author,
            narrator = narrator,
            description = AudibleDescriptionPolicy.resolveCatalogDescription(
                publisherSummary = publisherSummary,
                merchandisingSummary = merchandisingSummary,
            ),
            coverUrl = productImages?.get("500")
                ?: productImages?.get("882")
                ?: productImages?.values?.firstOrNull(),
            durationMin = runtimeLengthMin,
            language = language,
            publisher = publisherName,
            publishedYear = publishedYear,
        )
    }

    /**
     * Perform a blocking HTTP GET, returning the response body as a string.
     */
    private suspend fun httpGet(url: String): String? = suspendCoroutine { continuation ->
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "ForgeAndFable/1.0")
            .get()
            .build()

        val call = httpClient.newCall(request)
        call.enqueue(object : okhttp3.Callback {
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
}
