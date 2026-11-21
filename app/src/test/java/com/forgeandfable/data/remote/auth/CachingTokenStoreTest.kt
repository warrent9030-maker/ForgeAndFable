package com.forgeandfable.data.remote.auth

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CachingTokenStoreTest {

    @Test
    fun readsHitTheStoreOncePerProvider() = runBlocking {
        val torBoxReads = AtomicInteger()
        val realDebridReads = AtomicInteger()
        val store = CachingTokenStore { provider ->
            when (provider) {
                DebridProviderKey.TORBOX -> {
                    torBoxReads.incrementAndGet()
                    "torbox-token"
                }
                DebridProviderKey.REAL_DEBRID -> {
                    realDebridReads.incrementAndGet()
                    "real-debrid-token"
                }
            }
        }

        repeat(3) { assertEquals("torbox-token", store.get(DebridProviderKey.TORBOX)) }
        assertEquals("real-debrid-token", store.get(DebridProviderKey.REAL_DEBRID))

        assertEquals(1, torBoxReads.get())
        assertEquals(1, realDebridReads.get())
    }

    @Test
    fun absentTokenIsCachedToo() = runBlocking {
        val reads = AtomicInteger()
        val store = CachingTokenStore {
            reads.incrementAndGet()
            null
        }

        assertNull(store.get(DebridProviderKey.TORBOX))
        assertNull(store.get(DebridProviderKey.TORBOX))

        assertEquals(1, reads.get())
    }

    @Test
    fun putAndEvictWriteThroughWithoutReload() = runBlocking {
        val reads = AtomicInteger()
        val store = CachingTokenStore {
            reads.incrementAndGet()
            "persisted-token"
        }

        store.put(DebridProviderKey.TORBOX, "typed-token")
        assertEquals("typed-token", store.get(DebridProviderKey.TORBOX))

        // Evict marks "cleared": the backing store was emptied by the same
        // write, so reads stay absent without consulting it again.
        store.evict(DebridProviderKey.TORBOX)
        assertNull(store.get(DebridProviderKey.TORBOX))
        assertNull(store.get(DebridProviderKey.TORBOX))

        assertEquals(0, reads.get())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun observersReadCurrentCredentialsAfterEachWrite() = runTest {
        val store = CachingTokenStore { null }
        val observed = mutableListOf<Pair<String?, String?>>()
        store.changes.onEach {
            observed += store.get(DebridProviderKey.TORBOX) to store.get(DebridProviderKey.REAL_DEBRID)
        }.launchIn(backgroundScope)
        runCurrent()

        store.put(DebridProviderKey.TORBOX, "torbox-token")
        runCurrent()
        store.put(DebridProviderKey.REAL_DEBRID, "real-debrid-token")
        runCurrent()
        store.evict(DebridProviderKey.TORBOX)
        runCurrent()
        store.evict(DebridProviderKey.REAL_DEBRID)
        runCurrent()

        assertEquals(
            listOf(
                null to null,
                "torbox-token" to null,
                "torbox-token" to "real-debrid-token",
                null to "real-debrid-token",
                null to null,
            ),
            observed,
        )
    }
}
