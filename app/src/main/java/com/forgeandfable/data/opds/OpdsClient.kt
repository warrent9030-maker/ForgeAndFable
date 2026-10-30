package com.forgeandfable.data.opds

import com.forgeandfable.di.PublicApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.UnknownServiceException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

/** A catalogue address as typed, split into a clean URL and any `user:password@` in it. */
data class OpdsAddress(val url: String, val username: String?, val password: String?) {
    override fun toString(): String = "OpdsAddress(${url.toHttpUrlOrNull()?.host})"
}

/**
 * Fetches OPDS documents from the user's own catalogue server, and only
 * there: credentials go to the catalogue's origin and nowhere else, and
 * nothing is logged, since catalogue URLs can carry keys.
 */
@Singleton
class OpdsClient internal constructor(
    private val baseClient: OkHttpClient,
    /** Off only in tests, which serve feeds over plain HTTP. */
    private val requireHttps: Boolean,
) {
    // Same connection pool and timeouts as the shared client, without its debug logging.
    @Inject
    constructor(@PublicApiClient publicClient: OkHttpClient) : this(
        baseClient = publicClient.newBuilder()
            .apply {
                interceptors().clear()
                networkInterceptors().clear()
            }
            .build(),
        requireHttps = true,
    )

    private val searchTemplates = ConcurrentHashMap<String, String>()

    /** The client for [catalogue]'s requests, downloads included. */
    fun httpClient(catalogue: OpdsCatalogue): OkHttpClient {
        val origin = catalogue.url.toHttpUrlOrNull() ?: return baseClient
        val authorization = basicAuthorization(catalogue) ?: return baseClient
        return baseClient.newBuilder().addNetworkInterceptor(SameOriginAuthorization(origin, authorization)).build()
    }

    /** The Authorization header for [url] (a cover, say), or null unless it is on the catalogue's own server. */
    fun authorizationFor(catalogue: OpdsCatalogue, url: String): String? {
        val origin = catalogue.url.toHttpUrlOrNull() ?: return null
        val target = url.toHttpUrlOrNull() ?: return null
        return basicAuthorization(catalogue)?.takeIf { sameOrigin(origin, target) }
    }

    suspend fun fetchFeed(catalogue: OpdsCatalogue, url: String): OpdsFeed = withContext(Dispatchers.IO) {
        val (body, documentUrl) = fetch(catalogue, url)
        OpdsParser.parseFeed(body, documentUrl)
    }

    /** The feed URL that searches [catalogue] for [query]. */
    suspend fun searchUrl(catalogue: OpdsCatalogue, search: OpdsSearch, query: String): String {
        val template = when (search) {
            is OpdsSearch.Template -> search.template
            is OpdsSearch.Description -> searchTemplates[search.url] ?: withContext(Dispatchers.IO) {
                val (body, documentUrl) = fetch(catalogue, search.url)
                val parsed = runCatching { OpdsParser.parseOpenSearchTemplate(body, documentUrl) }.getOrNull()
                (parsed ?: throw OpdsException(OpdsError.SEARCH_UNAVAILABLE))
                    .also { searchTemplates[search.url] = it }
            }
        }
        return OpdsParser.fillSearchTemplate(template, query)
    }

    private fun fetch(catalogue: OpdsCatalogue, url: String): Pair<String, String> {
        val httpUrl = url.toHttpUrlOrNull() ?: throw OpdsException(OpdsError.INVALID_URL)
        if (requireHttps && httpUrl.scheme != "https") throw OpdsException(OpdsError.HTTPS_REQUIRED)
        val request = Request.Builder()
            .url(httpUrl)
            .header("Accept", ACCEPT)
            .header("User-Agent", "ForgeAndFable/1.0")
            .build()
        try {
            httpClient(catalogue).newCall(request).execute().use { response ->
                when {
                    response.code == 401 || response.code == 403 -> throw OpdsException(
                        if (catalogue.hasCredentials) OpdsError.AUTH_FAILED else OpdsError.AUTH_REQUIRED,
                    )
                    response.code == 404 || response.code == 410 -> throw OpdsException(OpdsError.NOT_FOUND)
                    !response.isSuccessful -> throw OpdsException(OpdsError.SERVER)
                }
                val body = response.body ?: throw OpdsException(OpdsError.NOT_OPDS)
                if (body.contentLength() > MAX_DOCUMENT_BYTES) throw OpdsException(OpdsError.TOO_LARGE)
                val source = body.source()
                if (source.request(MAX_DOCUMENT_BYTES + 1)) throw OpdsException(OpdsError.TOO_LARGE)
                val text = source.buffer.readString(body.contentType()?.charset() ?: Charsets.UTF_8)
                val type = response.header("Content-Type").orEmpty().lowercase()
                if (type.contains("json") || text.trimStart().startsWith("{")) throw OpdsException(OpdsError.OPDS2)
                return text to response.request.url.toString()
            }
        } catch (error: OpdsException) {
            throw error
        } catch (error: UnknownServiceException) {
            // Android refuses cleartext, e.g. a redirect to http://.
            throw OpdsException(OpdsError.HTTPS_REQUIRED, error)
        } catch (error: SSLException) {
            throw OpdsException(OpdsError.INSECURE, error)
        } catch (error: IOException) {
            throw OpdsException(OpdsError.UNREACHABLE, error)
        }
    }

    private fun basicAuthorization(catalogue: OpdsCatalogue): String? =
        catalogue.username?.takeIf(String::isNotEmpty)?.let { Credentials.basic(it, catalogue.password.orEmpty(), Charsets.UTF_8) }

    /** Adds the credentials per hop, so a redirect to another host never receives them. */
    private class SameOriginAuthorization(private val origin: HttpUrl, private val authorization: String) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val request = chain.request()
            if (!sameOrigin(origin, request.url) || request.header("Authorization") != null) return chain.proceed(request)
            return chain.proceed(request.newBuilder().header("Authorization", authorization).build())
        }
    }

    companion object {
        private const val MAX_DOCUMENT_BYTES = 5L * 1024 * 1024
        private const val ACCEPT =
            "application/atom+xml;profile=opds-catalog, application/atom+xml, application/opensearchdescription+xml, application/xml;q=0.8, */*;q=0.5"

        private fun sameOrigin(a: HttpUrl, b: HttpUrl) = a.scheme == b.scheme && a.host == b.host && a.port == b.port

        /**
         * Reads the address the user typed: adds https:// when it has no scheme,
         * refuses http://, and lifts any `user:password@` out of the URL.
         */
        fun parseAddress(input: String): OpdsAddress {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) throw OpdsException(OpdsError.INVALID_URL)
            val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
            if (withScheme.startsWith("http://", ignoreCase = true)) throw OpdsException(OpdsError.HTTPS_REQUIRED)
            val url = withScheme.toHttpUrlOrNull() ?: throw OpdsException(OpdsError.INVALID_URL)
            return OpdsAddress(
                url = url.newBuilder().username("").password("").build().toString(),
                username = url.username.takeIf(String::isNotEmpty),
                password = url.password.takeIf(String::isNotEmpty),
            )
        }

        private val SCHEME = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://""")
    }
}
