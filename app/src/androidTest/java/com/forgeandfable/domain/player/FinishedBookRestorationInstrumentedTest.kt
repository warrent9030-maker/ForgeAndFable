package com.forgeandfable.domain.player

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.room.Room
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.ForgeAndFableApp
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/**
 * Cold-start restoration of the persisted playback descriptor against the real
 * [PlaybackService]. A finished book must not be restored at its end: the next
 * system Play (Quick Settings media card) on an ended player restarts it from
 * 0:00 and overwrites the finished progress.
 *
 * Seeds and cleans up its own rows, descriptor and a generated WAV file under
 * the app's managed downloads, so run it on a disposable device.
 */
@RunWith(AndroidJUnit4::class)
class FinishedBookRestorationInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context get() = instrumentation.targetContext
    private val playerManager: ForgePlayerManager
        get() = (context.applicationContext as ForgeAndFableApp).playerManager
    private val descriptors: PlaybackDescriptorStore get() = PlaybackDescriptorStore(context)

    private lateinit var database: AppDatabase
    private lateinit var audio: File
    private lateinit var controller: MediaController
    private var app: ActivityScenario<MainActivity>? = null

    private val bookId = nextId.also { nextId += 1 }

    @Before
    fun setUp() {
        // A second instance on the app's live database file: direct reads and writes are
        // shared, but the app's invalidation tracker won't see them, so Flows don't update.
        database = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()
        audio = File(context.filesDir, "downloads/instrumented-finished-restore.wav").also { writeSilentWav(it, AUDIO_SECONDS) }
        onMain { playerManager.stop() }
        descriptors.clear()
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        controller = onMain { MediaController.Builder(context, token).buildAsync() }.get(30, TimeUnit.SECONDS)
        eventually("player empty") { controller.mediaItemCount == 0 }
        // Android 15 denies audio focus to a background app with no media FGS.
        app = ActivityScenario.launch(MainActivity::class.java)
    }

    @After
    fun tearDown() {
        runCatching { onMain { playerManager.stop() } }
        if (::controller.isInitialized) onMain { controller.release() }
        app?.close()
        if (::database.isInitialized) {
            runBlocking { database.libraryItemDao().deleteById(bookId) }
            database.close()
        }
        if (::audio.isInitialized) audio.delete()
        descriptors.clear()
    }

    @Test
    fun aFinishedBookIsNotRestoredAndSystemPlayNeverRestartsIt() {
        seedBook(positionMs = END_MS, completed = true)
        persistDescriptor(positionMs = END_MS)

        playerManager.restorePersistedPlayback()

        SystemClock.sleep(NOTHING_HAPPENS_MS)
        repeat(2) {
            onMain { controller.play() }
            SystemClock.sleep(NOTHING_HAPPENS_MS)
            onMain {
                assertEquals("a finished book must not be loaded by Play #${it + 1}", 0, controller.mediaItemCount)
                assertFalse(controller.isPlaying)
            }
        }
        val progress = runBlocking { database.progressDao().getByItemId(bookId) }
        assertTrue("finished progress must survive", progress?.isCompleted == true)
        assertNull("a finished book's descriptor is dropped", descriptors.read())
    }

    @Test
    fun anUnfinishedBookIsStillRestoredPausedAtItsPosition() {
        seedBook(positionMs = SAVED_MS, completed = false)
        persistDescriptor(positionMs = SAVED_MS)

        playerManager.restorePersistedPlayback()

        eventually("unfinished book restored") { controller.mediaItemCount > 0 && controller.mediaMetadata.title?.toString() == TITLE }
        onMain {
            assertFalse("restoration loads paused", controller.playWhenReady)
            val position = controller.currentPosition
            assertTrue("expected to restore near $SAVED_MS ms, was at $position ms", position in SAVED_MS - 2_000..SAVED_MS + 2_000)
        }
        assertEquals(bookId, descriptors.read()?.libraryItemId)
    }

    // ── helpers ──────────────────────────────────────────────────

    private fun seedBook(positionMs: Long, completed: Boolean) = runBlocking {
        database.libraryItemDao().insert(
            LibraryItemEntity(
                id = bookId,
                title = TITLE,
                author = "Restoration Author",
                mediaType = MediaType.AUDIOBOOK,
                format = MediaFormat.MP3,
                source = ContentSource.LOCAL,
                sourceId = "instrumented-$bookId",
                durationMs = AUDIO_SECONDS * 1_000L,
                localFilePath = audio.absolutePath,
                downloadStatus = DownloadStatus.DOWNLOADED,
            ),
        )
        database.progressDao().upsert(
            ProgressEntity(
                libraryItemId = bookId,
                progress = if (completed) 1.0 else positionMs.toDouble() / (AUDIO_SECONDS * 1_000L),
                positionMs = positionMs,
                // Newest on the device, so resumption considers this book and not another one.
                lastUpdatedAt = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(365),
                isCompleted = completed,
            ),
        )
    }

    private fun persistDescriptor(positionMs: Long) = descriptors.write(
        PlaybackDescriptor(
            libraryItemId = bookId,
            urls = listOf(audio.absolutePath),
            title = TITLE,
            author = "Restoration Author",
            positionMs = positionMs,
            updatedAt = System.currentTimeMillis(),
        ),
    )

    private fun eventually(what: String, timeoutMs: Long = 20_000L, condition: () -> Boolean) {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < deadline) {
            if (onMain(condition)) return
            SystemClock.sleep(100)
        }
        fail("Timed out waiting for: $what")
    }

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
        var nextId = 9_401L
        const val TITLE = "Finished Restore Book"
        const val AUDIO_SECONDS = 60L
        const val END_MS = AUDIO_SECONDS * 1_000L
        const val SAVED_MS = 20_000L
        const val NOTHING_HAPPENS_MS = 3_000L
    }
}
