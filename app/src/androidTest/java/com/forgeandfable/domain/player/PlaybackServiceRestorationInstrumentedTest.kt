package com.forgeandfable.domain.player

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.MainActivity
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Drives Media3 service restoration against the real [PlaybackService]: a
 * controller or headset Play with nothing loaded resumes the last audiobook
 * (onPlaybackResumption), and the service being destroyed and recreated keeps
 * the singleton player's book and position.
 *
 * Seeds and cleans up its own rows and a generated WAV file under the app's
 * managed downloads, so run it on a disposable device rather than one holding
 * a real library.
 */
@RunWith(AndroidJUnit4::class)
class PlaybackServiceRestorationInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext

    private lateinit var database: AppDatabase
    private lateinit var audio: File
    private val controllers = mutableListOf<MediaController>()

    private var app: ActivityScenario<MainActivity>? = null

    // Fresh ids per test: the singleton player keeps the last book's id after a controller clears it.
    private val audiobookId = nextId
    private val olderAudiobookId = nextId + 1
    private val ebookId = (nextId + 2).also { nextId += 10 }
    private val savedPositionMs = 20_000L

    @Before
    fun setUp() {
        database = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()
        audio = File(context.filesDir, "downloads/instrumented-restoration.wav").also { writeSilentWav(it, AUDIO_SECONDS) }
        val controller = connect()
        // Start every test from an empty session, as after a cold start with nothing restored.
        onMain {
            controller.stop()
            controller.clearMediaItems()
        }
        eventually("player cleared") { controller.mediaItemCount == 0 }
        clearDescriptor()
    }

    @After
    fun tearDown() {
        controllers.firstOrNull()?.let { controller ->
            runCatching {
                onMain {
                    controller.pause()
                    controller.stop()
                    controller.clearMediaItems()
                }
            }
        }
        onMain { controllers.forEach { it.release() } }
        controllers.clear()
        app?.close()
        app = null
        if (::database.isInitialized) {
            runBlocking {
                listOf(audiobookId, olderAudiobookId, ebookId).forEach { database.libraryItemDao().deleteById(it) }
            }
            database.close()
        }
        if (::audio.isInitialized) audio.delete()
        clearDescriptor()
    }

    @Test
    fun playWithNothingLoadedResumesTheLastAudiobookAtItsSavedPosition() {
        seedAudiobook(audiobookId, "Restoration Book", positionMs = savedPositionMs, updatedAt = newest())
        val controller = controllers.first()
        bringAppToFront()

        onMain { controller.play() }

        eventually("resumed book is playing") {
            controller.mediaMetadata.title?.toString() == "Restoration Book" && controller.isPlaying
        }
        val position = onMain { controller.currentPosition }
        assertTrue("expected to resume near $savedPositionMs ms, was at $position ms", position in savedPositionMs - 2_000..savedPositionMs + 5_000)
    }

    @Test
    fun headsetPlayWithNothingLoadedResumesInTheForeground() {
        seedAudiobook(audiobookId, "Headset Book", positionMs = savedPositionMs, updatedAt = newest())
        val controller = controllers.first()

        sendMediaButton(KeyEvent.KEYCODE_MEDIA_PLAY)

        eventually("headset Play resumed the book") {
            controller.mediaMetadata.title?.toString() == "Headset Book" && controller.isPlaying
        }
        eventually("service is in the foreground while playing") { playbackServiceForeground() == true }
        val position = onMain { controller.currentPosition }
        assertTrue("expected to resume near $savedPositionMs ms, was at $position ms", position >= savedPositionMs - 2_000)
    }

    @Test
    fun resumptionSkipsANewerEbookForTheLastAudiobook() {
        seedAudiobook(olderAudiobookId, "Older Audiobook", positionMs = savedPositionMs, updatedAt = newest() - 60_000L)
        runBlocking {
            database.libraryItemDao().insert(item(ebookId, "Newer Ebook").copy(mediaType = MediaType.EBOOK, format = MediaFormat.EPUB, localFilePath = null))
            database.progressDao().upsert(ProgressEntity(libraryItemId = ebookId, progress = 0.5, currentPage = 10, lastUpdatedAt = newest()))
        }
        val controller = controllers.first()
        bringAppToFront()

        onMain { controller.play() }

        eventually("audiobook resumed instead of the ebook") {
            controller.mediaMetadata.title?.toString() == "Older Audiobook" && controller.isPlaying
        }
    }

    @Test
    fun aFinishedLastBookIsNotRestarted() {
        seedAudiobook(audiobookId, "Finished Book", positionMs = 0L, updatedAt = newest(), completed = true)
        val controller = controllers.first()

        onMain { controller.play() }

        SystemClock.sleep(NOTHING_HAPPENS_MS)
        onMain {
            assertEquals("a finished book must not be loaded", 0, controller.mediaItemCount)
            assertFalse(controller.isPlaying)
        }
    }

    @Test
    fun recreatedServiceKeepsTheLoadedBookAndPosition() {
        seedAudiobook(audiobookId, "Recreated Book", positionMs = savedPositionMs, updatedAt = newest())
        val first = controllers.first()
        bringAppToFront()
        onMain { first.play() }
        eventually("book playing before the service goes away") {
            first.mediaMetadata.title?.toString() == "Recreated Book" && first.isPlaying
        }
        SystemClock.sleep(1_500)
        onMain { first.pause() }
        eventually("paused") { !first.isPlaying }
        val pausedAt = onMain { first.currentPosition }

        // App closed, every controller gone and the service stopped: what the system does to a paused, idle service.
        app?.close()
        app = null
        onMain { first.release() }
        controllers.remove(first)
        context.stopService(Intent(context, PlaybackService::class.java))
        eventually("service destroyed") { playbackServiceForeground() == null }

        val second = connect()
        onMain {
            assertEquals("Recreated Book", second.mediaMetadata.title?.toString())
            assertEquals(Player.STATE_READY, second.playbackState)
            val restoredAt = second.currentPosition
            assertTrue("position moved from $pausedAt to $restoredAt across service recreation", abs(restoredAt - pausedAt) <= 1_000)
        }
        bringAppToFront()
        onMain { second.play() }
        eventually("playback continues on the recreated service") { second.isPlaying }
        SystemClock.sleep(1_500)
        val continuedAt = onMain { second.currentPosition }
        assertTrue("expected playback to continue past $pausedAt ms, was at $continuedAt ms", continuedAt > pausedAt)
    }

    // ── helpers ──────────────────────────────────────────────────

    private fun seedAudiobook(id: Long, title: String, positionMs: Long, updatedAt: Long, completed: Boolean = false) = runBlocking {
        database.libraryItemDao().insert(item(id, title))
        database.progressDao().upsert(
            ProgressEntity(
                libraryItemId = id,
                progress = if (completed) 1.0 else positionMs.toDouble() / (AUDIO_SECONDS * 1_000L),
                positionMs = positionMs,
                lastUpdatedAt = updatedAt,
                isCompleted = completed,
            ),
        )
    }

    private fun item(id: Long, title: String) = LibraryItemEntity(
        id = id,
        title = title,
        author = "Restoration Author",
        mediaType = MediaType.AUDIOBOOK,
        format = MediaFormat.MP3,
        source = ContentSource.LOCAL,
        sourceId = "instrumented-$id",
        durationMs = AUDIO_SECONDS * 1_000L,
        localFilePath = audio.absolutePath,
        downloadStatus = DownloadStatus.DOWNLOADED,
    )

    /** Newer than any real progress row, so the seeded book is the one to resume. */
    private fun newest() = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(365)

    /**
     * Android 15 denies audio focus to a background app with no media foreground
     * service, so in-app Play is driven with the app on screen, as a user would.
     */
    private fun bringAppToFront() {
        if (app == null) app = ActivityScenario.launch(MainActivity::class.java)
    }

    private fun connect(): MediaController {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val controller = onMain { MediaController.Builder(context, token).buildAsync() }.get(30, TimeUnit.SECONDS)
        controllers += controller
        return controller
    }

    private fun sendMediaButton(keyCode: Int) {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON)
            .setClass(context, PlaybackService::class.java)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ContextCompat.startForegroundService(context, intent)
    }

    /** True or false while the service runs, null once it is gone. */
    @Suppress("DEPRECATION")
    private fun playbackServiceForeground(): Boolean? =
        context.getSystemService(ActivityManager::class.java)
            .getRunningServices(Int.MAX_VALUE)
            .firstOrNull { it.service.className == PlaybackService::class.java.name }
            ?.foreground

    private fun clearDescriptor() {
        context.getSharedPreferences("playback_descriptor", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun eventually(what: String, timeoutMs: Long = 20_000L, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (onMain(condition)) return
            SystemClock.sleep(100)
        }
        fail("Timed out waiting for: $what")
    }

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

    /** 8 kHz, 8-bit mono PCM silence: playable by ExoPlayer's WAV extractor and small. */
    private fun writeSilentWav(file: File, seconds: Long) {
        file.parentFile?.mkdirs()
        val sampleRate = 8_000
        val dataSize = (sampleRate * seconds).toInt()
        RandomAccessFile(file, "rw").use { out ->
            out.setLength(0)
            out.writeBytes("RIFF"); out.writeIntLe(36 + dataSize); out.writeBytes("WAVE")
            out.writeBytes("fmt "); out.writeIntLe(16); out.writeShortLe(1); out.writeShortLe(1)
            out.writeIntLe(sampleRate); out.writeIntLe(sampleRate); out.writeShortLe(1); out.writeShortLe(8)
            out.writeBytes("data"); out.writeIntLe(dataSize)
            out.write(ByteArray(dataSize) { 0x80.toByte() })
        }
    }

    private fun RandomAccessFile.writeIntLe(value: Int) = write(byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte(), (value shr 24).toByte()))
    private fun RandomAccessFile.writeShortLe(value: Int) = write(byteArrayOf(value.toByte(), (value shr 8).toByte()))

    private companion object {
        var nextId = 9_301L
        const val AUDIO_SECONDS = 120L
        const val NOTHING_HAPPENS_MS = 3_000L
    }
}
