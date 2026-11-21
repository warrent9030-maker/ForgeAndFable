package com.forgeandfable.data.remote.auth

import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class TokenInterceptorTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun explicitAuthorizationHeaderIsPreserved() {
        server.enqueue(MockResponse().setResponseCode(200))
        val client = OkHttpClient.Builder()
            .addInterceptor(TokenInterceptor(FakeTokenProvider("saved-token")))
            .build()

        client.newCall(
            Request.Builder()
                .url(server.url("/v1/api/user/me"))
                .header("Authorization", "Bearer typed-token")
                .build(),
        ).execute().close()

        val authorizationHeaders = server.takeRequest().headers.values("Authorization")
        assertEquals(listOf("Bearer typed-token"), authorizationHeaders)
    }

    @Test
    fun realDebridInterceptorUsesRealDebridToken() {
        server.enqueue(MockResponse().setResponseCode(200))
        val client = OkHttpClient.Builder()
            .addInterceptor(
                TokenInterceptor(
                    FakeTokenProvider(
                        torBoxToken = "torbox-token",
                        realDebridToken = "real-debrid-token",
                    ),
                    DebridProviderKey.REAL_DEBRID,
                ),
            )
            .build()

        client.newCall(
            Request.Builder()
                .url(server.url("/rest/1.0/user"))
                .build(),
        ).execute().close()

        assertEquals("Bearer real-debrid-token", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun torBoxInterceptorStillUsesTorBoxTokenByDefault() {
        server.enqueue(MockResponse().setResponseCode(200))
        val client = OkHttpClient.Builder()
            .addInterceptor(
                TokenInterceptor(
                    FakeTokenProvider(
                        torBoxToken = "torbox-token",
                        realDebridToken = "real-debrid-token",
                    ),
                ),
            )
            .build()

        client.newCall(
            Request.Builder()
                .url(server.url("/v1/api/user/me"))
                .build(),
        ).execute().close()

        assertEquals("Bearer torbox-token", server.takeRequest().getHeader("Authorization"))
    }

    @Test
    fun providerTokenWritesAndClearsAreIsolated() = kotlinx.coroutines.runBlocking {
        val provider = FakeTokenProvider(
            torBoxToken = "existing-torbox-token",
            realDebridToken = null,
        )

        provider.saveToken(DebridProviderKey.REAL_DEBRID, "real-debrid-token")
        assertEquals("existing-torbox-token", provider.getToken())
        assertEquals("real-debrid-token", provider.getToken(DebridProviderKey.REAL_DEBRID))

        provider.clearToken(DebridProviderKey.REAL_DEBRID)
        assertEquals("existing-torbox-token", provider.getToken())
        assertNull(provider.getToken(DebridProviderKey.REAL_DEBRID))
    }

    private class FakeTokenProvider(
        torBoxToken: String? = null,
        realDebridToken: String? = null,
    ) : TokenProvider {
        constructor(token: String?) : this(torBoxToken = token)

        private var torBoxToken: String? = torBoxToken
        private var realDebridToken: String? = realDebridToken
        override val tokenChanges = MutableStateFlow(0L)

        override suspend fun getToken(): String? = torBoxToken
        override suspend fun saveToken(token: String) = saveToken(DebridProviderKey.TORBOX, token)
        override suspend fun clearToken() = clearToken(DebridProviderKey.TORBOX)
        override suspend fun getToken(provider: DebridProviderKey): String? = when (provider) {
            DebridProviderKey.TORBOX -> torBoxToken
            DebridProviderKey.REAL_DEBRID -> realDebridToken
        }
        override suspend fun saveToken(provider: DebridProviderKey, token: String) {
            when (provider) {
                DebridProviderKey.TORBOX -> torBoxToken = token
                DebridProviderKey.REAL_DEBRID -> realDebridToken = token
            }
            tokenChanges.value++
        }
        override suspend fun clearToken(provider: DebridProviderKey) {
            when (provider) {
                DebridProviderKey.TORBOX -> torBoxToken = null
                DebridProviderKey.REAL_DEBRID -> realDebridToken = null
            }
            tokenChanges.value++
        }
    }
}
