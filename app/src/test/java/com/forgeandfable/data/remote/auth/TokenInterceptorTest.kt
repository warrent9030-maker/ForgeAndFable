package com.forgeandfable.data.remote.auth

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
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

    private class FakeTokenProvider(
        private val token: String?,
    ) : TokenProvider {
        override suspend fun getToken(): String? = token
        override suspend fun saveToken(token: String) = Unit
        override suspend fun clearToken() = Unit
    }
}
