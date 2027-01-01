package com.forgeandfable.domain.player

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.ComponentName
import android.content.Intent
import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.core.app.ActivityScenario
import com.forgeandfable.MainActivity
import androidx.work.WorkManager
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.download.DownloadNotificationManager
import com.forgeandfable.domain.download.DownloadProgressState
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.TimeUnit

/** Run on a disposable API 33+ device: uses the real Hilt app database and queue receiver. */
@RunWith(AndroidJUnit4::class)
class NotificationActionsInstrumentedTest {
    @get:Rule val permission = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val system get() = context.getSystemService(NotificationManager::class.java)
    private val ids = listOf(97_101L, 97_102L)
    private lateinit var database: AppDatabase
    private lateinit var notifications: DownloadNotificationManager
    private var wifiEnabled = false
    private var dataEnabled = false
    private var seeded = false
    private var browser: MediaBrowser? = null
    private var audio: java.io.File? = null
    private var activity: ActivityScenario<MainActivity>? = null

    @Before
    fun setUp() {
        wifiEnabled = shell("settings get global wifi_on").trim() == "1"
        dataEnabled = shell("settings get global mobile_data").trim() == "1"
        shell("svc wifi disable")
        shell("svc data disable")
        database = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()
        assumeTrue(ids.all { runBlocking { database.libraryItemDao().getById(it) == null } })
        seeded = true
        notifications = DownloadNotificationManager(context)
        notifications.createChannels()
        ids.forEach { seed(it) }
    }

    @After
    fun tearDown() {
        try {
            instrumentation.runOnMainSync { browser?.run { stop(); clearMediaItems(); release() } }
            activity?.close()
            if (seeded) {
                ids.forEach { id ->
                    WorkManager.getInstance(context).cancelUniqueWork(DebridDownloadRetryWorker.workName(id))
                        .result.get(10, TimeUnit.SECONDS)
                    if (::notifications.isInitialized) notifications.cancelItem(id)
                    if (::database.isInitialized) runBlocking { database.libraryItemDao().deleteById(id) }
                }
            }
            if (::notifications.isInitialized) notifications.cancelSummary()
            if (::database.isInitialized) database.close()
            audio?.delete()
        } finally {
            if (wifiEnabled) shell("svc wifi enable")
            if (dataEnabled) shell("svc data enable")
        }
    }

    @Test
    fun itemActionsPauseResumeAndCancelTheAddressedDownload() {
        val id = ids.first()
        notifications.notifyItem(state(id))
        val active = posted(id)
        assertEquals(listOf("Pause", "Cancel"), titles(active))
        action(active, "Pause").actionIntent.send()
        eventually { item(id).downloadStatus == DownloadStatus.PAUSED }
        assertFalse(item(id).downloadCancellationRequested)
        assertEquals(0.4f, item(id).downloadProgress)
        eventually { titles(posted(id)) == listOf("Resume", "Cancel") }
        val paused = posted(id)
        action(paused, "Resume").actionIntent.send()
        eventually { item(id).downloadStatus == DownloadStatus.QUEUED }
        eventually {
            WorkManager.getInstance(context).getWorkInfosForUniqueWork(
                DebridDownloadRetryWorker.workName(id),
            ).get(10, TimeUnit.SECONDS).isNotEmpty()
        }
        assertFalse(item(id).downloadCancellationRequested)
        eventually { titles(posted(id)) == listOf("Pause", "Cancel") }
        action(posted(id), "Cancel").actionIntent.send()
        eventually { item(id).downloadCancellationRequested && !isPosted(id) }
        assertEquals(DownloadStatus.NONE, item(id).downloadStatus)
        assertEquals(0f, item(id).downloadProgress)
        assertEquals(DownloadStatus.DOWNLOADING, item(ids.last()).downloadStatus)
    }

    /** ACTION_PAUSE_ALL pauses all active downloads in the DB and does not resume pre-existing downloads afterward. */
    @Test
    fun summaryPauseAllPausesBothDownloadsWithoutCancelling() {
        notifications.notifySummary(ids.map(::state))
        eventually { system.activeNotifications.any { it.id == DownloadNotificationManager.SUMMARY_NOTIFICATION_ID } }
        val summary = system.activeNotifications.single {
            it.id == DownloadNotificationManager.SUMMARY_NOTIFICATION_ID
        }.notification
        assertEquals(listOf("Pause all"), titles(summary))
        action(summary, "Pause all").actionIntent.send()
        eventually { ids.all { item(it).downloadStatus == DownloadStatus.PAUSED } }
        ids.forEach { assertFalse(item(it).downloadCancellationRequested) }
    }

    @Test
    fun emptySummaryAndCancelledItemOfferNoTransferActions() {
        notifications.notifySummary(emptyList())
        eventually { system.activeNotifications.any { it.id == DownloadNotificationManager.SUMMARY_NOTIFICATION_ID } }
        val summary = system.activeNotifications.single {
            it.id == DownloadNotificationManager.SUMMARY_NOTIFICATION_ID
        }.notification
        assertTrue(titles(summary).isEmpty())
        notifications.notifyItem(state(ids.first()).copy(isCancelled = true))
        assertTrue(titles(posted(ids.first())).isEmpty())
    }

    @Test
    fun playbackNotificationActionsPauseAndResumeLocalAudio() {
        activity = ActivityScenario.launch(Intent(context, MainActivity::class.java))
        val file = java.io.File(context.filesDir, "notification-test.wav").also { audio = it }
        val samples = 8_000 * 120
        val header = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(samples * 2).array()
        file.outputStream().use { it.write(header); it.write(ByteArray(samples * 2)) }
        runBlocking {
            database.libraryItemDao().insert(item(ids.first()).copy(
                mediaType = MediaType.AUDIOBOOK, format = MediaFormat.MP3,
                localFilePath = file.absolutePath, downloadStatus = DownloadStatus.DOWNLOADED,
            ))
        }
        var future: com.google.common.util.concurrent.ListenableFuture<MediaBrowser>? = null
        instrumentation.runOnMainSync {
            future = MediaBrowser.Builder(context, SessionToken(
                context, ComponentName(context, PlaybackService::class.java),
            )).buildAsync()
        }
        val controller = future!!.get(30, TimeUnit.SECONDS).also { browser = it }
        instrumentation.runOnMainSync {
            controller.setMediaItem(MediaItem.Builder().setMediaId(ids.first().toString()).build())
            controller.prepare()
            controller.play()
        }
        eventually { onMain { controller.isPlaying } }
        eventually { mediaNotification()?.actions?.any { it.title.toString().contains("Pause", true) } == true }
        mediaNotification()!!.actions.single { it.title.toString().contains("Pause", true) }.actionIntent.send()
        eventually { onMain { !controller.playWhenReady } }
        eventually { mediaNotification()?.actions?.any { it.title.toString().equals("Play", true) } == true }
        mediaNotification()!!.actions.single { it.title.toString().equals("Play", true) }.actionIntent.send()
        eventually { onMain { controller.isPlaying } }
    }

    private fun mediaNotification() = system.activeNotifications.firstOrNull {
        it.notification.category == Notification.CATEGORY_TRANSPORT
    }?.notification

    private fun onMain(block: () -> Boolean): Boolean {
        var result = false
        instrumentation.runOnMainSync { result = block() }
        return result
    }

    private fun seed(id: Long, status: DownloadStatus = DownloadStatus.DOWNLOADING) = runBlocking {
        database.libraryItemDao().insert(LibraryItemEntity(
            id = id, title = "Notification test $id", author = "Device test",
            mediaType = MediaType.EBOOK, format = MediaFormat.EPUB,
            source = ContentSource.CUSTOM_SCRAPER, sourceId = "notification-test-$id",
            downloadStatus = status, downloadProgress = 0.4f,
        ))
    }

    private fun state(id: Long) = DownloadProgressState(id, "Notification test $id", progress = 0.4f)
    private fun item(id: Long) = runBlocking { database.libraryItemDao().getById(id)!! }
    private fun isPosted(id: Long) = system.activeNotifications.any {
        it.id == DownloadNotificationManager.notificationId(id)
    }
    private fun posted(id: Long): Notification {
        eventually { isPosted(id) }
        return system.activeNotifications.single {
            it.id == DownloadNotificationManager.notificationId(id)
        }.notification
    }
    private fun titles(notification: Notification) = notification.actions.orEmpty().map { it.title.toString() }
    private fun action(notification: Notification, title: String) = notification.actions.single {
        it.title.toString() == title
    }
    private fun eventually(predicate: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000
        while (!predicate()) {
            check(SystemClock.elapsedRealtime() < deadline) { "Timed out waiting for notification action state" }
            SystemClock.sleep(50)
        }
    }
    private fun shell(command: String): String = instrumentation.uiAutomation.executeShellCommand(command)
        .use { descriptor -> java.io.FileInputStream(descriptor.fileDescriptor).bufferedReader().use { it.readText() } }
}
