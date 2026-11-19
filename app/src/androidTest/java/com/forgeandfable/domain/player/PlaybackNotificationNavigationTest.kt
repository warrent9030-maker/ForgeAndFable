package com.forgeandfable.domain.player

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.forgeandfable.MainActivity
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.DownloadStatus
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Uses the real Hilt app, playback service and notification on a disposable API 33+ device. */
@RunWith(AndroidJUnit4::class)
class PlaybackNotificationNavigationTest {
    @get:Rule val permission = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val itemId = 97_201L
    private val title = "Notification navigation audiobook"
    private lateinit var database: AppDatabase
    private lateinit var activity: MainActivity
    private lateinit var player: ForgePlayerManager
    private lateinit var audio: File

    @Before
    fun startLocalPlayback() {
        audio = File(context.filesDir, "notification-navigation.wav")
        val samples = 8_000 * 180
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(samples * 2).array()
        audio.outputStream().use { it.write(header); it.write(ByteArray(samples * 2)) }
        database = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()
        runBlocking {
            database.libraryItemDao().insert(LibraryItemEntity(
                id = itemId, title = title, author = "Device test",
                mediaType = MediaType.AUDIOBOOK, format = MediaFormat.MP3,
                source = ContentSource.CUSTOM_SCRAPER, sourceId = "notification-navigation-$itemId",
                localFilePath = audio.absolutePath, downloadStatus = DownloadStatus.DOWNLOADED,
            ))
        }
        activity = instrumentation.startActivitySync(
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        ) as MainActivity
        instrumentation.runOnMainSync { player = activity.playerManager }
        runBlocking {
            player.loadAndPlay(audio.absolutePath, title, "Device test", libraryItemId = itemId)
        }
        compose.waitUntil(15_000) { player.playbackState.value.isPlaying && playbackNotification() != null }
        compose.onNodeWithText("Library").performClick()
        compose.onNodeWithContentDescription("Bookmark current position").assertDoesNotExist()
    }

    @After
    fun cleanUp() {
        if (::player.isInitialized) instrumentation.runOnMainSync { player.stop() }
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().forEach { it.finish() }
        }
        instrumentation.waitForIdleSync()
        if (::database.isInitialized) {
            runBlocking { database.libraryItemDao().deleteById(itemId) }
            database.close()
        }
        if (::audio.isInitialized) audio.delete()
    }

    @Test
    fun notificationBodyOpensActivePlayerFromLibraryAndOnRepeatedTap() {
        notificationBody().send()
        assertActivePlayer()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Bookmark current position").assertDoesNotExist()
        notificationBody().send()
        assertActivePlayer()
    }

    @Test
    fun notificationBodyOpensActivePlayerAfterTaskRemoved() {
        val body = notificationBody()
        instrumentation.runOnMainSync { activity.finishAndRemoveTask() }
        body.send()
        assertActivePlayer()
    }

    private fun assertActivePlayer() {
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("NOW PLAYING").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("NOW PLAYING").assertIsDisplayed()
        compose.onAllNodesWithText(title).onFirst().assertIsDisplayed()
        compose.onNodeWithContentDescription("Bookmark current position").assertIsDisplayed()
        org.junit.Assert.assertEquals(itemId, player.playbackState.value.libraryItemId)
    }

    private fun playbackNotification(): Notification? = context.getSystemService(NotificationManager::class.java)
        .activeNotifications.firstOrNull { it.notification.category == Notification.CATEGORY_TRANSPORT }?.notification

    private fun notificationBody(): PendingIntent = checkNotNull(playbackNotification()?.contentIntent)
}
