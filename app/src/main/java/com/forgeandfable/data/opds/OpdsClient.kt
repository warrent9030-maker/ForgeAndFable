package com.forgeandfable.data.opds

import com.forgeandfable.di.PublicApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.Dns
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.InetAddress
import java.net.UnknownServiceException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

/** A catalogue address as typed, split into a clean URL and any `user:password@` in it. */
data class OpdsAddress(val url: String, val username: String?, val password: String?) {
    /** A home server on plain http://, which the user is warned about before it's saved. */
    val isPlainHttp: Boolean get() = url.startsWith("http://")

    override fun toString(): String = "OpdsAddress(${url.toHttpUrlOrNull()?.host})"
}

/**
 * Fetches OPDS documents from the user's own catalogue server, and only
 * there: credentials go to the catalogue's origin and nowhere else, and
 * nothing is logged, since catalogue URLs can carry keys.
 *
 * https:// everywhere, except for a server on the home network, which may
 * use plain http:// ([OpdsHomeNetwork]). Redirects are followed here rather
 * than by OkHttp, so each hop is checked: a home server can't send the
 * client on to a public http:// address.
 */
@Singleton
class OpdsClient internal constructor(
    client: OkHttpClient,
    /** Off only in tests, which serve feeds over plain HTTP. */
    private val requireHttps: Boolean,
    lookup: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
) {
    // Same connection pool and timeouts as the shared client, without its debug logging.
    @Inject
    constructor(@PublicApiClient publicClient: OkHttpClient) : this(
        client = publicClient.newBuilder()
            .apply {
                interceptors().clear()
                networkInterceptors().clear()
            }
            .build(),
        requireHttps = true,
    )

    private val baseClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .dns(HomeNetworkDns(client.dns, lookup))
        .addInterceptor(CheckedRedirects(requireHttps))
        .build()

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
        if (requireHttps && httpUrl.scheme != "https" && !OpdsHomeNetwork.looksHome(httpUrl.host)) {
            throw OpdsException(OpdsError.HTTPS_REQUIRED)
        }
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
        } catch (error: NotHomeNetworkException) {
            // An http:// name that resolves to a public address.
            throw OpdsException(OpdsError.HTTPS_REQUIRED, error)
        } catch (error: RefusedRedirectException) {
            throw OpdsException(OpdsError.HTTPS_REQUIRED, error)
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
            // A home server's requests travel under a stand-in name; compare its real host.
            val target = OpdsHomeNetwork.untunnel(request.url)
            if (!sameOrigin(origin, target) || request.header("Authorization") != null) return chain.proceed(request)
            return chain.proceed(request.newBuilder().header("Authorization", authorization).build())
        }
    }

    /**
     * Sends http:// requests to home servers under their stand-in names, and
     * follows redirects one checked hop at a time. Callers see the real URLs.
     */
    private class CheckedRedirects(private val requireHttps: Boolean) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            var request = chain.request()
            repeat(MAX_REDIRECTS + 1) {
                val response = chain.proceed(outgoing(request)).newBuilder().request(request).build()
                val next = response.takeIf { it.isRedirect }?.header("Location")?.let(request.url::resolve)
                    ?: return response
                response.close()
                if (requireHttps && next.scheme == "http" && !OpdsHomeNetwork.looksHome(next.host)) throw RefusedRedirectException()
                request = request.newBuilder().url(next).removeHeader("Host").removeHeader("Authorization").build()
            }
            throw RefusedRedirectException()
        }

        private fun outgoing(request: Request): Request {
            val url = request.url
            if (!requireHttps || url.scheme != "http") return request
            if (!OpdsHomeNetwork.looksHome(url.host)) throw NotHomeNetworkException()
            return request.newBuilder().url(OpdsHomeNetwork.tunnel(url)).header("Host", hostHeader(url)).build()
        }

        private fun hostHeader(url: HttpUrl): String {
            val host = if (':' in url.host) "[${url.host}]" else url.host
            return if (url.port == HttpUrl.defaultPort(url.scheme)) host else "$host:${url.port}"
        }
    }

    /** Stand-in names resolve to their home server's addresses, private ones only; anything else as before. */
    private class HomeNetworkDns(private val fallback: Dns, private val lookup: (String) -> List<InetAddress>) : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val real = OpdsHomeNetwork.tunnelledHost(hostname) ?: return fallback.lookup(hostname)
            return OpdsHomeNetwork.resolveHome(real, lookup)
        }
    }

    companion object {
        private const val MAX_DOCUMENT_BYTES = 5L * 1024 * 1024
        private const val MAX_REDIRECTS = 10
        private const val ACCEPT =
            "application/atom+xml;profile=opds-catalog, application/atom+xml, application/opensearchdescription+xml, application/xml;q=0.8, */*;q=0.5"

        private fun sameOrigin(a: HttpUrl, b: HttpUrl) = a.scheme == b.scheme && a.host == b.host && a.port == b.port

        /**
         * Reads the address the user typed: adds https:// when it has no scheme,
         * allows http:// only for a home server, and lifts any `user:password@`
         * out of the URL.
         */
        fun parseAddress(input: String): OpdsAddress {
            val trimmed = input.trim()
            if (trimmed.isEmpty() || trimmed.any(Char::isWhitespace)) throw OpdsException(OpdsError.INVALID_URL)
            val withScheme = if (SCHEME.containsMatchIn(trimmed)) trimmed else "https://$trimmed"
            val url = withScheme.toHttpUrlOrNull() ?: throw OpdsException(OpdsError.INVALID_URL)
            if (url.scheme == "http" && !OpdsHomeNetwork.looksHome(url.host)) throw OpdsException(OpdsError.HTTPS_REQUIRED)
            return OpdsAddress(
                url = url.newBuilder().username("").password("").build().toString(),
                username = url.username.takeIf(String::isNotEmpty),
                password = url.password.takeIf(String::isNotEmpty),
            )
        }

        private val SCHEME = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*://""")
    }
}
