package com.forgeandfable.domain.player

import android.content.ComponentName
import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/**
 * Drives the real Android Auto browse contract against [PlaybackService].
 *
 * Android Auto is a MediaBrowser client, so connecting a MediaBrowser to the
 * running service exercises the same [CarMediaSessionCallback] code path a car
 * head unit uses — without needing a head unit.
 *
 * Seeds and cleans up its own rows in the app database, so run this on a
 * disposable device rather than one holding a real library.
 */
@RunWith(AndroidJUnit4::class)
class CarMediaBrowseInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext

    private lateinit var database: AppDatabase
    private lateinit var browser: MediaBrowser

    /** High ids so seeded rows are identifiable and removable. */
    private val seedIds = (9_001L..9_007L).toList()
    private val ebookId = 9_100L
    private val coverUrl = "https://example.test/cover.jpg"

    @Before
    fun setUp() {
        database = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()
        runBlocking {
            seedIds.forEachIndexed { index, id ->
                database.libraryItemDao().insert(audiobook(id, "Test Book ${index + 1}", "Test Author"))
            }
            database.libraryItemDao().insert(
                audiobook(ebookId, "Test Ebook", "Test Author").copy(mediaType = MediaType.EBOOK),
            )
        }

        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        browser = onMain { MediaBrowser.Builder(context, token).buildAsync() }
            .get(30, TimeUnit.SECONDS)
    }

    @After
    fun tearDown() {
        if (::browser.isInitialized) {
            instrumentation.runOnMainSync { browser.release() }
        }
        if (::database.isInitialized) {
            runBlocking {
                (seedIds + ebookId).forEach { database.libraryItemDao().deleteById(it) }
            }
            database.close()
        }
    }

    @Test
    fun libraryRootIsBrowsable() {
        val root = await(onMain { browser.getLibraryRoot(null) })
        assertEquals(LibraryResult.RESULT_SUCCESS, root.resultCode)
        assertEquals(CarMediaSessionCallback.ROOT_ID, root.value!!.mediaId)
    }

    @Test
    fun browseItemPreservesArtworkWithoutPlaybackUri() {
        val mediaId = seedIds.first().toString()
        val result = await(onMain { browser.getItem(mediaId) })

        assertEquals(LibraryResult.RESULT_SUCCESS, result.resultCode)
        val item = checkNotNull(result.value)
        assertEquals(mediaId, item.mediaId)
        assertEquals(coverUrl, item.mediaMetadata.artworkUri?.toString())
        assertNull(item.localConfiguration)
    }

    @Test
    fun pagesDoNotRepeatItems() {
        val first = titlesOf(children(page = 0, pageSize = 3))
        val second = titlesOf(children(page = 1, pageSize = 3))

        assertEquals(3, first.size)
        assertEquals(3, second.size)
        assertTrue(
            "page 0 and page 1 overlap: $first vs $second",
            first.intersect(second.toSet()).isEmpty(),
        )
    }

    @Test
    fun walkingEveryPageYieldsEachSeededBookExactlyOnce() {
        val walked = mutableListOf<String>()
        var page = 0
        while (page < 50) {
            val batch = titlesOf(children(page = page, pageSize = 3))
            if (batch.isEmpty()) break
            walked += batch
            page++
        }

        val seededTitles = walked.filter { it.startsWith("Test Book") }
        assertEquals(
            "seeded books should appear exactly once across pages",
            seedIds.size,
            seededTitles.size,
        )
        assertEquals(seededTitles.size, seededTitles.toSet().size)
    }

    @Test
    fun ebooksAreNotOfferedToTheCar() {
        val allTitles = mutableListOf<String>()
        var page = 0
        while (page < 50) {
            val batch = titlesOf(children(page = page, pageSize = 10))
            if (batch.isEmpty()) break
            allTitles += batch
            page++
        }
        assertTrue("ebook leaked into car browse: $allTitles", "Test Ebook" !in allTitles)
    }

    @Test
    fun searchReturnsMatchingBooks() {
        val search = await(onMain { browser.search("Test Book 2", null) })
        assertEquals(LibraryResult.RESULT_SUCCESS, search.resultCode)

        val results = titlesOf(searchResult("Test Book 2", page = 0, pageSize = 10))
        assertTrue("expected a match, got $results", results.isNotEmpty())
        assertEquals("Test Book 2", results.first())
    }

    @Test
    fun searchMatchesOnAuthor() {
        await(onMain { browser.search("Test Author", null) })
        val results = titlesOf(searchResult("Test Author", page = 0, pageSize = 20))
        assertTrue(
            "author search should return the seeded books, got $results",
            results.count { it.startsWith("Test Book") } >= seedIds.size,
        )
    }

    @Test
    fun searchResultsPageWithoutRepeating() {
        await(onMain { browser.search("Test Author", null) })
        val first = titlesOf(searchResult("Test Author", page = 0, pageSize = 2))
        val second = titlesOf(searchResult("Test Author", page = 1, pageSize = 2))

        assertEquals(2, first.size)
        assertEquals(2, second.size)
        assertTrue(
            "search pages overlap: $first vs $second",
            first.intersect(second.toSet()).isEmpty(),
        )
    }

    // ── helpers ──────────────────────────────────────────────────

    private fun children(page: Int, pageSize: Int): List<MediaItem> {
        val result = await(
            onMain {
                browser.getChildren(CarMediaSessionCallback.ROOT_ID, page, pageSize, null)
            },
        )
        assertEquals(LibraryResult.RESULT_SUCCESS, result.resultCode)
        return result.value ?: ImmutableList.of()
    }

    private fun searchResult(query: String, page: Int, pageSize: Int): List<MediaItem> {
        val result = await(onMain { browser.getSearchResult(query, page, pageSize, null) })
        assertEquals(LibraryResult.RESULT_SUCCESS, result.resultCode)
        return result.value ?: ImmutableList.of()
    }

    private fun titlesOf(items: List<MediaItem>): List<String> =
        items.map { it.mediaMetadata.title?.toString().orEmpty() }

    private fun <T> await(future: ListenableFuture<T>): T = future.get(30, TimeUnit.SECONDS)

    /** Media3 controllers must be created and called on the application thread. */
    private fun <T> onMain(block: () -> T): T {
        var result: T? = null
        var failure: Throwable? = null
        instrumentation.runOnMainSync {
            runCatching(block).fold(onSuccess = { result = it }, onFailure = { failure = it })
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun audiobook(id: Long, title: String, author: String) = LibraryItemEntity(
        id = id,
        title = title,
        author = author,
        coverUrl = coverUrl,
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.M4B,
        source = ContentSource.CUSTOM_SCRAPER,
        sourceId = "instrumented-$id",
    )
}
