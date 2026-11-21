package com.forgeandfable.domain.player

import android.content.ComponentName
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.MainActivity
import com.forgeandfable.ForgeAndFableApp
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.di.DebugDatabaseEntryPoint
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class NotificationPreviousChapterTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private lateinit var scenario: ActivityScenario<MainActivity>
    private lateinit var manager: ForgePlayerManager
    private lateinit var database: AppDatabase
    private lateinit var controller: MediaController
    private lateinit var audio: File
    private val itemId = System.nanoTime()

    @Before
    fun setUp() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        manager = (context.applicationContext as ForgeAndFableApp).playerManager
        database = EntryPointAccessors.fromApplication(context, DebugDatabaseEntryPoint::class.java).database()
        audio = File(context.cacheDir, "previous-$itemId.wav")
        val samples = 30 * 8_000 * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + samples).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(samples).array()
        audio.outputStream().use { it.write(header); it.write(ByteArray(samples)) }
        val future = onMain {
            MediaController.Builder(context, SessionToken(context, ComponentName(context, PlaybackService::class.java)))
                .buildAsync()
        }
        controller = future.get(30, TimeUnit.SECONDS)
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) onMain { controller.release() }
        if (::manager.isInitialized) onMain { manager.stop() }
        if (::database.isInitialized) {
            runBlocking { database.libraryItemDao().deleteById(itemId) }
        }
        if (::audio.isInitialized) audio.delete()
        if (::scenario.isInitialized) scenario.close()
    }

    @Test
    fun singleFileChaptersRestartThenGoBackNearStart() {
        load(parts = 1, chapterCount = 3)
        assertPrevious(27_000, 20_000)
        assertPrevious(25_000, 10_000)
        assertPrevious(1_000, 0)
    }

    @Test
    fun multiFileChaptersRestartThenGoBackNearStart() {
        load(parts = 3, chapterCount = 3)
        assertPrevious(67_000, 60_000)
        assertPrevious(65_000, 30_000)
        assertPrevious(1_000, 0)
        assertPrevious(67_000, 30_000, previousMediaItem = true)
        assertPrevious(37_000, 0, previousMediaItem = true)
    }

    @Test
    fun singleChapterRestartsAtBookBeginning() {
        load(parts = 1, chapterCount = 1)
        assertPrevious(17_000, 0)
        assertPrevious(1_000, 0)
    }

    private fun load(parts: Int, chapterCount: Int) {
        val chapterLength = if (parts == 1) 10_000L else 30_000L
        runBlocking {
            database.libraryItemDao().insert(LibraryItemEntity(
                id = itemId, title = "Previous regression", author = "Test", coverUrl = null,
                mediaType = MediaType.AUDIOBOOK, format = MediaFormat.M4B,
                source = ContentSource.CUSTOM_SCRAPER, sourceId = "previous-$itemId",
            ))
            database.chapterDao().insertAll((0 until chapterCount).map { index ->
                ChapterEntity(libraryItemId = itemId, chapterIndex = index, title = "Chapter $index",
                    startMs = index * chapterLength, endMs = (index + 1) * chapterLength,
                    sourcePartIndex = if (parts == 1) 0 else index)
            })
            manager.loadAndPlay(urls = List(parts) { audio.absolutePath }, title = "Previous regression",
                libraryItemId = itemId, partDurationsMs = if (parts == 1) emptyList() else List(parts) { 30_000L },
                playWhenReady = false)
        }
        await { manager.exoPlayer.playbackState == Player.STATE_READY && controller.mediaItemCount == parts }
        assertTrue(onMain { controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS) })
    }

    private fun assertPrevious(from: Long, expected: Long, previousMediaItem: Boolean = false) {
        onMain { manager.seekTo(from) }
        await { manager.exoPlayer.playbackState == Player.STATE_READY }
        val fromPart = if (onMain { controller.mediaItemCount } > 1) (from / 30_000).toInt() else 0
        await { controller.currentMediaItemIndex == fromPart && controller.currentPosition == from - fromPart * 30_000L }
        onMain {
            if (previousMediaItem) {
                assertTrue(controller.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))
                controller.seekToPreviousMediaItem()
            } else {
                controller.seekToPrevious()
            }
        }
        await {
            val state = manager.playbackState.value
            state.positionMs == expected && manager.exoPlayer.playbackState == Player.STATE_READY
        }
        assertEquals(expected, onMain { manager.playbackState.value.positionMs })
        val part = if (onMain { controller.mediaItemCount } > 1) (expected / 30_000).toInt() else 0
        await { controller.currentMediaItemIndex == part && controller.currentPosition == expected - part * 30_000L }
    }

    private fun await(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15)
        while (System.nanoTime() < deadline) {
            if (onMain(condition)) return
            Thread.sleep(20)
        }
        assertTrue("Timed out waiting for playback state", onMain(condition))
    }

    private fun <T> onMain(block: () -> T): T = runBlocking(Dispatchers.Main) { block() }
}
