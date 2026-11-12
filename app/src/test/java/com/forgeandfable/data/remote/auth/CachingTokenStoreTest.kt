package com.forgeandfable.data.remote.auth

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.runBlocking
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
}
