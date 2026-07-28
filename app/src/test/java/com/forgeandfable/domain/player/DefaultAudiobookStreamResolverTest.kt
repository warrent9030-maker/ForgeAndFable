package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.RealDebridApi
import com.forgeandfable.data.remote.TorBoxApi
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Proxy

class DefaultAudiobookStreamResolverTest {
    private val tokenProvider = object : TokenProvider {
        override suspend fun getToken() = null
        override suspend fun saveToken(token: String) = Unit
        override suspend fun clearToken() = Unit
        override suspend fun getToken(provider: DebridProviderKey) = null
        override suspend fun saveToken(provider: DebridProviderKey, token: String) = Unit
        override suspend fun clearToken(provider: DebridProviderKey) = Unit
    }
    private val resolver = DefaultAudiobookStreamResolver(
        tokenProvider,
        TorBoxRepository(Proxy.newProxyInstance(TorBoxApi::class.java.classLoader, arrayOf(TorBoxApi::class.java)) { _, _, _ -> null } as TorBoxApi),
        RealDebridRepository(Proxy.newProxyInstance(RealDebridApi::class.java.classLoader, arrayOf(RealDebridApi::class.java)) { _, _, _ -> null } as RealDebridApi),
    )

    @Test fun acceptsAudioHttpsByExtension() = runTest {
        val result = resolver.resolve(item("https://cdn.example/book.m4b?sig=secret"))
        assertTrue(result is AudiobookStreamResult.Playable)
    }

    @Test fun rejectsMagnetAndGenericPage() = runTest {
        assertEquals(AudiobookStreamResult.NoPlayableAudio, resolver.resolve(item("magnet:?xt=urn:btih:abc")))
        assertEquals(AudiobookStreamResult.NoPlayableAudio, resolver.resolve(item("https://example.com/books/123")))
    }

    @Test fun missingProviderTokenIsTypedAndDoesNotExposeSecrets() = runTest {
        val result = resolver.resolve(item("https://torbox.app/file", ContentSource.TORBOX))
        assertEquals(AudiobookStreamResult.ProviderUnavailable("TorBox"), result)
    }

    private fun item(url: String, source: ContentSource = ContentSource.CUSTOM_SCRAPER) = LibraryItemEntity(
        title = "Book", author = "Author", mediaType = MediaType.AUDIOBOOK, format = MediaFormat.UNKNOWN,
        source = source, sourceId = "durable-id", remoteUrl = url, downloadStatus = DownloadStatus.NONE,
    )
}
