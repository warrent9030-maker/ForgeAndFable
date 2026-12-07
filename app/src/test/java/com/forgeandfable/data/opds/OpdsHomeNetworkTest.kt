package com.forgeandfable.data.opds

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/** OPDS over plain http:// to home servers only (chief 6e061473, after PR #128). */
class OpdsHomeNetworkTest {
    private lateinit var server: MockWebServer
    private lateinit var otherServer: MockWebServer
    private val publicAddress = InetAddress.getByName("93.184.216.34")
    private val lookups = mutableListOf<String>()

    /** Every name is this machine, except "rebound" and names with a dot, which are public. */
    private val lookup: (String) -> List<InetAddress> = { name ->
        lookups += name
        if (name == "rebound" || '.' in name) listOf(publicAddress) else listOf(InetAddress.getByName("127.0.0.1"))
    }

    /** The production policy (https unless home), on a fake resolver. */
    private val client = OpdsClient(OkHttpClient(), requireHttps = true, lookup = lookup)

    @Before
    fun setUp() {
        server = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
        otherServer = MockWebServer().apply { start(InetAddress.getByName("127.0.0.1"), 0) }
    }

    @After
    fun tearDown() {
        server.shutdown()
        otherServer.shutdown()
    }

    @Test
    fun `private, loopback, link-local and unique-local addresses are home, public ones aren't`() {
        listOf("10.1.2.3", "172.16.0.1", "172.31.255.255", "192.168.1.20", "127.0.0.1", "169.254.10.1", "::1", "fd12:3456::1", "fe80::1", "[fd00::5]")
            .forEach { assertTrue(it, OpdsHomeNetwork.looksHome(it)) }
        listOf("8.8.8.8", "172.32.0.1", "172.15.255.255", "11.0.0.1", "192.169.0.1", "2001:4860:4860::8888", "0.0.0.0")
            .forEach { assertFalse(it, OpdsHomeNetwork.looksHome(it)) }
    }

    @Test
    fun `local and single-label names may be home, internet names may not`() {
        listOf("nas.local", "Calibre", "calibre-web", "NAS.LOCAL.").forEach { assertTrue(it, OpdsHomeNetwork.looksHome(it)) }
        listOf("books.example.com", "example.local.attacker.com", "").forEach { assertFalse(it, OpdsHomeNetwork.looksHome(it)) }
    }

    @Test
    fun `a home-looking name is used only when every address it resolves to is private`() {
        assertEquals(listOf(InetAddress.getByName("127.0.0.1")), OpdsHomeNetwork.resolveHome("calibre", lookup))
        assertTrue(runCatching { OpdsHomeNetwork.resolveHome("rebound", lookup) }.exceptionOrNull() is NotHomeNetworkException)
        assertTrue(runCatching { OpdsHomeNetwork.resolveHome("books.example.com", lookup) }.exceptionOrNull() is NotHomeNetworkException)
        // A literal needs no lookup.
        lookups.clear()
        OpdsHomeNetwork.resolveHome("192.168.1.20", lookup)
        assertTrue(lookups.isEmpty())
    }

    @Test
    fun `stand-in names round-trip, and other names aren't taken for one`() {
        listOf("192.168.1.20", "nas.local", "fd12:3456:789a:1::42", "living-room-" + "x".repeat(50) + ".local").forEach { host ->
            val url = "http://placeholder:8080/opds?x=1".toHttpUrl().newBuilder().host(host).build()
            val tunnelled = OpdsHomeNetwork.tunnel(url)
            assertTrue(tunnelled.host, tunnelled.host.endsWith(".${OpdsHomeNetwork.TUNNEL_DOMAIN}"))
            assertTrue(tunnelled.host.split('.').all { it.length <= 63 })
            assertEquals(url, OpdsHomeNetwork.untunnel(tunnelled))
        }
        assertNull(OpdsHomeNetwork.tunnelledHost("books.example.com"))
        assertNull(OpdsHomeNetwork.tunnelledHost("hzz.${OpdsHomeNetwork.TUNNEL_DOMAIN}"))
    }

    @Test
    fun `a host too long to fit a DNS name fails closed`() {
        // A multi-label .local name ~120 chars hex-encodes past 253 octets.
        val longHost = "a".repeat(60) + "." + "b".repeat(55) + ".local"
        val url = "http://placeholder/opds".toHttpUrl().newBuilder().host(longHost).build()

        assertTrue(runCatching { OpdsHomeNetwork.tunnel(url) }.exceptionOrNull() is NotHomeNetworkException)
    }

    @Test
    fun `a home server is reached over http with its own Host header and the sign-in`() = runBlocking {
        server.enqueue(atom("""<feed xmlns="http://www.w3.org/2005/Atom"><title>Home</title></feed>"""))
        val url = server.url("/opds").newBuilder().host("calibre").build()

        val feed = client.fetchFeed(catalogue(url.toString(), "reader", "s3cret"), url.toString())

        assertEquals("Home", feed.title)
        val request = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("calibre:${server.port}", request.getHeader("Host"))
        assertEquals("Basic cmVhZGVyOnMzY3JldA==", request.getHeader("Authorization"))
        assertEquals("/opds", request.path)
    }

    @Test
    fun `a home name that resolves to a public address is refused before anything is sent`() = runBlocking {
        val url = server.url("/opds").newBuilder().host("rebound").build().toString()

        assertEquals(OpdsError.HTTPS_REQUIRED, errorOf { client.fetchFeed(catalogue(url, "reader", "s3cret"), url) })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `public http addresses stay refused`() = runBlocking {
        assertEquals(OpdsError.HTTPS_REQUIRED, errorOf { client.fetchFeed(catalogue("http://books.example.com/opds"), "http://books.example.com/opds") })
        assertEquals(OpdsError.HTTPS_REQUIRED, addressError("http://books.example.com/opds"))
        assertEquals(OpdsError.HTTPS_REQUIRED, addressError("http://8.8.8.8/opds"))
        assertTrue(OpdsClient.parseAddress("http://192.168.1.20:8080/opds").isPlainHttp)
        assertTrue(OpdsClient.parseAddress("http://nas.local/opds").isPlainHttp)
        assertFalse(OpdsClient.parseAddress("books.example.com/opds").isPlainHttp)
    }

    @Test
    fun `a home server can't redirect to a public http address`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://books.example.com/feed"))
        val url = server.url("/opds").newBuilder().host("calibre").build().toString()

        assertEquals(OpdsError.HTTPS_REQUIRED, errorOf { client.fetchFeed(catalogue(url, "reader", "s3cret"), url) })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a redirect to another home server is followed without the sign-in`() = runBlocking {
        val elsewhere = otherServer.url("/moved").newBuilder().host("other-nas").build()
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", elsewhere.toString()))
        otherServer.enqueue(atom("""<feed xmlns="http://www.w3.org/2005/Atom"><title>Moved</title><link rel="next" href="?page=2"/></feed>"""))
        val url = server.url("/opds").newBuilder().host("calibre").build().toString()

        val feed = client.fetchFeed(catalogue(url, "reader", "s3cret"), url)

        assertEquals("Basic cmVhZGVyOnMzY3JldA==", server.takeRequest(1, TimeUnit.SECONDS)?.getHeader("Authorization"))
        val moved = otherServer.takeRequest(1, TimeUnit.SECONDS)!!
        assertNull(moved.getHeader("Authorization"))
        assertEquals("other-nas:${otherServer.port}", moved.getHeader("Host"))
        // Links resolve against the real address, not the stand-in name.
        assertEquals(elsewhere.newBuilder().query("page=2").build().toString(), feed.nextUrl)
    }

    @Test
    fun `a home server's links stay on http only while they stay home`() {
        val xml = """
            <feed xmlns="http://www.w3.org/2005/Atom"><title>T</title>
              <link rel="next" href="http://192.168.1.20:8080/opds?page=2"/>
              <entry><title>Book</title>
                <link rel="http://opds-spec.org/acquisition" href="http://cdn.example.com/b.epub" type="application/epub+zip"/>
              </entry>
            </feed>
        """.trimIndent()

        val feed = OpdsParser.parseFeed(xml, "http://192.168.1.20:8080/opds")

        assertEquals("http://192.168.1.20:8080/opds?page=2", feed.nextUrl)
        assertEquals("https://cdn.example.com/b.epub", feed.entries.single().acquisitions.single().url)
        // An https feed never sends anyone to http, home or not.
        assertEquals("https://192.168.1.20:8080/opds?page=2", OpdsParser.parseFeed(xml, "https://books.example.com/opds").nextUrl)
    }

    @Test
    fun `the release network config allows cleartext only for the stand-in domain`() {
        val config = java.io.File("src/main/res/xml/network_security_config.xml").readText()
        assertTrue(config.contains("""<base-config cleartextTrafficPermitted="false" />"""))
        val permitted = Regex("""<domain-config cleartextTrafficPermitted="true">(.*?)</domain-config>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(config).map { it.groupValues[1].trim() }.toList()
        assertEquals(listOf("""<domain includeSubdomains="true">${OpdsHomeNetwork.TUNNEL_DOMAIN}</domain>"""), permitted)
    }

    private fun catalogue(url: String, username: String? = null, password: String? = null) =
        OpdsCatalogue(id = "c1", title = "Home", url = url, username = username, password = password)

    private fun atom(body: String) = MockResponse().setHeader("Content-Type", "application/atom+xml").setBody(body)

    private suspend fun errorOf(block: suspend () -> Unit): OpdsError? =
        (runCatching { block() }.exceptionOrNull() as? OpdsException)?.error

    private fun addressError(input: String): OpdsError? =
        (runCatching { OpdsClient.parseAddress(input) }.exceptionOrNull() as? OpdsException)?.error
}
