package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class CoverArtEnricherTest {
    @Test
    fun `deduplicates normalized title author lookups and batches updates`() = runTest {
        val calls = AtomicInteger(0)
        val items = listOf(item("Dune", " Frank Herbert ", "one"), item(" dune ", "Frank   Herbert", "two"))
        val updates = mutableListOf<CoverArtUpdate>()
        CoverArtEnricher(
            lookup = { _, _, _ ->
                calls.incrementAndGet()
                Result.success(listOf(item("Dune", "Frank Herbert", "audible", "https://images.test/dune.jpg")))
            },
        ).enrich(listOf(SourceResult("source", items))) { updates += it }

        assertEquals(1, calls.get())
        assertEquals(listOf("one", "two"), updates.map { it.sourceItem.sourceId })
    }

    @Test
    fun `caps ranked candidates and never caches signed urls`() = runTest {
        val calls = AtomicInteger(0)
        var now = 0L
        val enricher = CoverArtEnricher(
            lookup = { title, _, _ ->
                calls.incrementAndGet()
                Result.success(listOf(item(title, "Author", "cover", "https://images.test/$title.jpg?token=secret")))
            },
            nowMillis = { now },
            maxCandidates = 1,
        )
        val first = mutableListOf<CoverArtUpdate>()
        enricher.enrich(listOf(SourceResult("source", listOf(item("First", "Author", "1"), item("Second", "Author", "2"))))) { first += it }
        val second = mutableListOf<CoverArtUpdate>()
        enricher.enrich(listOf(SourceResult("source", listOf(item("First", "Author", "1"))))) { second += it }

        assertEquals(2, calls.get())
        assertEquals("1", first.single().sourceItem.sourceId)
        assertEquals("1", second.single().sourceItem.sourceId)
    }

    @Test
    fun `stale generation emits no updates`() = runTest {
        val updates = mutableListOf<CoverArtUpdate>()
        CoverArtEnricher(lookup = { _, _, _ -> Result.success(listOf(item("Dune", "Author", "1", "https://images.test/dune.jpg"))) })
            .enrich(listOf(SourceResult("source", listOf(item("Dune", "Author", "1")))), isCurrent = { false }) { updates += it }
        assertTrue(updates.isEmpty())
    }

    @Test
    fun `overlapping enrich calls share the in flight lookup`() = runTest {
        val calls = AtomicInteger(0)
        val enricher = CoverArtEnricher(lookup = { _, _, _ ->
            calls.incrementAndGet()
            delay(100)
            Result.success(listOf(item("Dune", "Author", "cover", "https://images.test/dune.jpg")))
        })
        val source = listOf(SourceResult("source", listOf(item("Dune", "Author", "1"))))
        val a = async { enricher.enrich(source) {} }
        val b = async { enricher.enrich(source) {} }
        a.await(); b.await()
        assertEquals(1, calls.get())
    }

    @Test
    fun `failed lookup is retried rather than negative cached`() = runTest {
        val calls = AtomicInteger(0)
        val enricher = CoverArtEnricher(lookup = { _, _, _ ->
            calls.incrementAndGet()
            Result.failure(IllegalStateException("temporary"))
        })
        val source = listOf(SourceResult("source", listOf(item("Dune", "Author", "1"))))
        enricher.enrich(source) {}
        enricher.enrich(source) {}
        assertEquals(2, calls.get())
    }

    @Test
    fun `shared semaphore caps concurrency across overlapping enrich calls`() = runTest {
        val active = AtomicInteger(0)
        val maximum = AtomicInteger(0)
        val enricher = CoverArtEnricher(lookup = { title, _, _ ->
            val current = active.incrementAndGet()
            maximum.updateAndGet { old -> maxOf(old, current) }
            delay(100)
            active.decrementAndGet()
            Result.success(listOf(item(title, "Author", title, "https://images.test/$title.jpg")))
        }, maxCandidates = 24, maxConcurrency = 4)
        val source = listOf(SourceResult("source", (0 until 12).map { item("Book $it", "Author", "$it") }))
        val jobs = (0 until 3).map { async { enricher.enrich(source) {} } }
        jobs.forEach { it.await() }
        assertTrue("maximum active lookups=${maximum.get()}", maximum.get() <= 4)
    }

    @Test
    fun `cancelling original lookup owner lets a live waiter retry`() = runTest {
        val calls = AtomicInteger(0)
        val enricher = CoverArtEnricher(lookup = { title, _, _ ->
            calls.incrementAndGet()
            delay(100)
            Result.success(listOf(item(title, "Author", "cover", "https://images.test/$title.jpg")))
        })
        val source = listOf(SourceResult("source", listOf(item("Dune", "Author", "1"))))
        val first = async { enricher.enrich(source) {} }
        delay(10)
        val second = async { enricher.enrich(source) {} }
        first.cancel()
        withTimeout(1_000) { second.await() }
        assertEquals(2, calls.get())
    }

    @Test
    fun `ttl expiry and capacity eviction cause fresh lookups`() = runTest {
        var now = 0L
        val calls = AtomicInteger(0)
        val enricher = CoverArtEnricher(
            lookup = { title, _, _ ->
                calls.incrementAndGet()
                Result.success(listOf(item(title, "Author", title, "https://images.test/$title.jpg")))
            },
            nowMillis = { now },
            cacheTtlMillis = 100,
            cacheCapacity = 2,
        )
        fun source(title: String) = listOf(SourceResult("s", listOf(item(title, "Author", title))))
        enricher.enrich(source("A")) {}
        enricher.enrich(source("A")) {}
        assertEquals(1, calls.get())
        now = 101
        enricher.enrich(source("A")) {}
        assertEquals(2, calls.get())
        enricher.enrich(source("B")) {}
        enricher.enrich(source("C")) {}
        enricher.enrich(source("A")) {}
        assertEquals(5, calls.get())
    }

    @Test
    fun `priority selects the highest ranked candidate across sources`() = runTest {
        val lookedUp = mutableListOf<String>()
        val updates = mutableListOf<CoverArtUpdate>()
        val enricher = CoverArtEnricher(
            lookup = { title, _, _ ->
                lookedUp += title
                Result.success(listOf(item(title, "Author", title, "https://images.test/$title.jpg")))
            },
            maxCandidates = 1,
        )
        enricher.enrich(
            listOf(
                SourceResult("first", listOf(item("Low", "Author", "low"))),
                SourceResult("second", listOf(item("High", "Author", "high"))),
            ),
            priority = { if (it.sourceId == "high") 100 else 1 },
        ) { updates += it }
        assertEquals(listOf("high"), lookedUp)
        assertEquals("high", updates.single().sourceItem.sourceId)
    }

    @Test
    fun `becoming stale while lookup is active suppresses updates`() = runTest {
        var current = true
        val updates = mutableListOf<CoverArtUpdate>()
        val enricher = CoverArtEnricher(lookup = { title, _, _ ->
            current = false
            delay(100)
            Result.success(listOf(item(title, "Author", "1", "https://images.test/$title.jpg")))
        })
        enricher.enrich(listOf(SourceResult("s", listOf(item("Dune", "Author", "1")))), isCurrent = { current }) { updates += it }
        assertTrue(updates.isEmpty())
    }

    private fun item(title: String, author: String, sourceId: String, coverUrl: String? = null) = LibraryItemEntity(
        title = title,
        author = author,
        coverUrl = coverUrl,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.MP3,
        source = ContentSource.AUDIBLE,
        sourceId = sourceId,
    )
}
