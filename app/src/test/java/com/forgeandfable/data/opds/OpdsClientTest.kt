package com.forgeandfable.data.opds

import kotlinx.coroutines.runBlocking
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
import java.util.concurrent.TimeUnit

class OpdsClientTest {
    private lateinit var server: MockWebServer
    private lateinit var otherServer: MockWebServer
    // Plain HTTP stands in for the catalogue; production clients refuse it.
    private val client = OpdsClient(OkHttpClient(), requireHttps = false)

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
        otherServer = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
        otherServer.shutdown()
    }

    @Test
    fun `fetches and parses a feed, resolving links against the final url`() = runBlocking {
        server.enqueue(atom("""<feed xmlns="http://www.w3.org/2005/Atom"><title>Root</title><link rel="next" href="?page=2"/></feed>"""))

        val feed = client.fetchFeed(catalogue(), server.url("/opds").toString())

        assertEquals("Root", feed.title)
        // Feed links come back as https; the test server's own http is only for fetching.
        assertEquals(secure("/opds?page=2"), feed.nextUrl)
    }

    @Test
    fun `sends the sign-in to the catalogue's server only, also across a redirect`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", otherServer.url("/elsewhere")))
        otherServer.enqueue(atom("""<feed xmlns="http://www.w3.org/2005/Atom"><title>Moved</title></feed>"""))

        client.fetchFeed(catalogue(username = "reader", password = "s3cret"), server.url("/opds").toString())

        assertEquals("Basic cmVhZGVyOnMzY3JldA==", server.takeRequest(1, TimeUnit.SECONDS)?.getHeader("Authorization"))
        assertNull(otherServer.takeRequest(1, TimeUnit.SECONDS)?.getHeader("Authorization"))
    }

    @Test
    fun `cover headers are only for the catalogue's own server`() {
        val catalogue = catalogue(username = "reader", password = "s3cret")

        assertEquals("Basic cmVhZGVyOnMzY3JldA==", client.authorizationFor(catalogue, server.url("/cover/1").toString()))
        assertNull(client.authorizationFor(catalogue, otherServer.url("/cover/1").toString()))
        assertNull(client.authorizationFor(catalogue(), server.url("/cover/1").toString()))
    }

    @Test
    fun `401 asks for a sign-in, or says it was refused when one was sent`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(401))

        assertEquals(OpdsError.AUTH_REQUIRED, errorOf { client.fetchFeed(catalogue(), server.url("/opds").toString()) })
        assertEquals(
            OpdsError.AUTH_FAILED,
            errorOf { client.fetchFeed(catalogue(username = "reader", password = "wrong"), server.url("/opds").toString()) },
        )
    }

    @Test
    fun `missing pages, server errors, html and opds 2 get their own messages`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(MockResponse().setHeader("Content-Type", "text/html").setBody("<html><body>Login</body></html>"))
        server.enqueue(MockResponse().setHeader("Content-Type", "application/opds+json").setBody("""{"metadata":{}}"""))
        val url = server.url("/opds").toString()

        assertEquals(OpdsError.NOT_FOUND, errorOf { client.fetchFeed(catalogue(), url) })
        assertEquals(OpdsError.SERVER, errorOf { client.fetchFeed(catalogue(), url) })
        assertEquals(OpdsError.NOT_OPDS, errorOf { client.fetchFeed(catalogue(), url) })
        assertEquals(OpdsError.OPDS2, errorOf { client.fetchFeed(catalogue(), url) })
    }

    @Test
    fun `an unreachable server says so`() = runBlocking {
        val url = server.url("/opds").toString()
        server.shutdown()

        assertEquals(OpdsError.UNREACHABLE, errorOf { client.fetchFeed(catalogue(), url) })
    }

    @Test
    fun `the real client refuses plain http before connecting`() = runBlocking {
        val strict = OpdsClient(OkHttpClient())

        assertEquals(OpdsError.HTTPS_REQUIRED, errorOf { strict.fetchFeed(catalogue(), server.url("/opds").toString()) })
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `search through an opensearch description fetches the template once`() = runBlocking {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/opensearchdescription+xml").setBody(
                """<OpenSearchDescription xmlns="http://a9.com/-/spec/opensearch/1.1/"><Url type="application/atom+xml" template="/opds/search/{searchTerms}"/></OpenSearchDescription>""",
            ),
        )
        val search = OpdsSearch.Description(server.url("/opds/osd").toString())

        assertEquals(secure("/opds/search/emma"), client.searchUrl(catalogue(), search, "emma"))
        assertEquals(secure("/opds/search/persuasion"), client.searchUrl(catalogue(), search, "persuasion"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a search description without a template says search is unavailable`() = runBlocking {
        server.enqueue(MockResponse().setBody("<html><body>Not here</body></html>"))
        val search = OpdsSearch.Description(server.url("/opds/osd").toString())

        assertEquals(OpdsError.SEARCH_UNAVAILABLE, errorOf { client.searchUrl(catalogue(), search, "emma") })
    }

    @Test
    fun `addresses get https, refuse http and give up their user info`() {
        assertEquals(OpdsAddress("https://books.example.com/opds", null, null), OpdsClient.parseAddress(" books.example.com/opds "))
        assertEquals(
            OpdsAddress("https://books.example.com/opds", "reader", "p@ss word"),
            OpdsClient.parseAddress("https://reader:p%40ss%20word@books.example.com/opds"),
        )
        assertEquals(OpdsError.HTTPS_REQUIRED, addressError("http://192.168.1.20:8080/opds"))
        assertEquals(OpdsError.INVALID_URL, addressError("ftp://books.example.com"))
        assertEquals(OpdsError.INVALID_URL, addressError("not a url"))
        assertEquals(OpdsError.INVALID_URL, addressError(""))
    }

    @Test
    fun `catalogue and address descriptions leave out the sign-in and path`() {
        val catalogue = catalogue(username = "reader", password = "s3cret").copy(url = "https://kavita.example.com/api/opds/KEY123")
        val address = OpdsAddress("https://kavita.example.com/api/opds/KEY123", "reader", "s3cret")

        listOf(catalogue.toString(), address.toString()).forEach { text ->
            assertFalse(text, text.contains("s3cret"))
            assertFalse(text, text.contains("KEY123"))
            assertTrue(text, text.contains("kavita.example.com"))
        }
    }

    private fun catalogue(username: String? = null, password: String? = null) =
        OpdsCatalogue(id = "c1", title = "Library", url = server.url("/opds").toString(), username = username, password = password)

    private fun secure(path: String) = server.url(path).newBuilder().scheme("https").build().toString()

    private fun atom(body: String) = MockResponse().setHeader("Content-Type", "application/atom+xml").setBody(body)

    private suspend fun errorOf(block: suspend () -> Unit): OpdsError? =
        (runCatching { block() }.exceptionOrNull() as? OpdsException)?.error

    private fun addressError(input: String): OpdsError? =
        (runCatching { OpdsClient.parseAddress(input) }.exceptionOrNull() as? OpdsException)?.error
}
