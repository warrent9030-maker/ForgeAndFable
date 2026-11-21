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
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
import com.forgeandfable.domain.readaloud.ReadAloudBook
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Uses the real Hilt app, playback service and notification on a disposable API 33+ device. */
@RunWith(AndroidJUnit4::class)
class PlaybackNotificationNavigationTest {
    @get:Rule val permission = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private var itemId = 0L
    private val title = "Notification navigation audiobook"
    private var ebookId = 0L
    private val ebookTitle = "Notification navigation speaking book"
    private lateinit var database: AppDatabase
    private lateinit var activity: MainActivity
    private lateinit var player: ForgePlayerManager
    private lateinit var audio: File
    private val insertedIds = mutableListOf<Long>()
    private val ebookFiles = mutableListOf<File>()

    @Before
    fun startLocalPlayback() {
        audio = File.createTempFile("notification-navigation-", ".wav", context.filesDir)
        val samples = 8_000 * 180
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + samples * 2).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8_000).putInt(16_000)
            .putShort(2).putShort(16).put("data".toByteArray()).putInt(samples * 2).array()
        audio.outputStream().use { it.write(header); it.write(ByteArray(samples * 2)) }
        database = Room.databaseBuilder(context, AppDatabase::class.java, AppDatabase.NAME).build()
        itemId = insertFixture(
            LibraryItemEntity(
                title = title, author = "Device test",
                mediaType = MediaType.AUDIOBOOK, format = MediaFormat.MP3,
                source = ContentSource.CUSTOM_SCRAPER, sourceId = UUID.randomUUID().toString(),
                localFilePath = audio.absolutePath, downloadStatus = DownloadStatus.DOWNLOADED,
            ),
        )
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
        if (::activity.isInitialized) instrumentation.runOnMainSync { activity.readAloudController.stop() }
        if (::player.isInitialized) instrumentation.runOnMainSync { player.stop() }
        instrumentation.runOnMainSync {
            ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().forEach { it.finish() }
        }
        instrumentation.waitForIdleSync()
        if (::database.isInitialized) {
            runBlocking {
                insertedIds.forEach { database.libraryItemDao().deleteById(it) }
            }
            database.close()
        }
        if (::audio.isInitialized) audio.delete()
        ebookFiles.forEach(File::delete)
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

    @Test
    fun readAloudNotificationOpensSpeakingBookInsteadOfPreviousAudiobook() {
        startSpeakingBook()
        notificationBody().send()
        assertSpeakingReader()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription("Bookmark this position").fetchSemanticsNodes().isEmpty()
        }
        instrumentation.runOnMainSync { activity.readAloudController.pause() }
        notificationBody().send()
        assertSpeakingReader()
    }

    @Test
    fun pausedReadAloudNotificationReplacesAnotherBooksReader() {
        startSpeakingBook()
        instrumentation.runOnMainSync { activity.readAloudController.pause() }
        val otherTitle = "Notification navigation other book"
        val otherId = createEbook(otherTitle).first
        context.startActivity(Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(MainActivity.EXTRA_OPEN_ITEM, otherId)
        })
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText("Read").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Read").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription("Bookmark this position").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(otherTitle).fetchSemanticsNodes().isNotEmpty()
        }
        notificationBody().send()
        assertSpeakingReader()
        // An already open speaking book must not gain another reader entry.
        val previousIntent = activity.intent
        notificationBody().send()
        compose.waitUntil(15_000) {
            var consumed = false
            instrumentation.runOnMainSync {
                consumed = activity.intent !== previousIntent && activity.intent.action == null
            }
            consumed
        }
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitUntil(15_000) {
            compose.onAllNodesWithText(otherTitle).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(ebookTitle).fetchSemanticsNodes().isEmpty()
        }
    }

    private fun createEbook(bookTitle: String): Pair<Long, String> {
        val text = "This book is being read aloud. ".repeat(200)
        val chapter = "<html xmlns=\"http://www.w3.org/1999/xhtml\"><head><title>$bookTitle</title></head><body><p>$text</p></body></html>"
        val file = File.createTempFile("notification-navigation-", ".epub", context.filesDir).also { ebookFiles += it }
        ZipOutputStream(file.outputStream()).use { zip ->
            mapOf(
                "mimetype" to "application/epub+zip",
                "META-INF/container.xml" to """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""",
                "book.opf" to """<package version="2.0" unique-identifier="id" xmlns="http://www.idpf.org/2007/opf"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">notification-test</dc:identifier><dc:title>$bookTitle</dc:title><dc:language>en</dc:language></metadata><manifest><item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="chapter"/></spine></package>""",
                "chapter.xhtml" to chapter,
            ).forEach { (path, content) ->
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        val id = insertFixture(
            LibraryItemEntity(
                title = bookTitle, author = "Device test",
                mediaType = MediaType.EBOOK, format = MediaFormat.EPUB,
                source = ContentSource.CUSTOM_SCRAPER, sourceId = UUID.randomUUID().toString(),
                localFilePath = file.absolutePath, downloadStatus = DownloadStatus.DOWNLOADED,
            ),
        )
        return id to chapter
    }

    private fun insertFixture(item: LibraryItemEntity): Long = runBlocking {
        database.libraryItemDao().insert(item).also { insertedIds += it }
    }

    private fun startSpeakingBook() {
        val (id, chapter) = createEbook(ebookTitle)
        ebookId = id
        instrumentation.runOnMainSync {
            activity.readAloudController.start(
                ReadAloudBook(ebookId, ebookTitle, "Device test", listOf(chapter), listOf(ebookTitle)),
                chapterIndex = 0, textOffset = 0,
            )
        }
        compose.waitUntil(30_000) {
            activity.readAloudController.state.value.isPlaying &&
                playbackNotification()?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString() == ebookTitle
        }
    }

    private fun assertSpeakingReader() {
        compose.waitUntil(15_000) {
            compose.onAllNodesWithContentDescription("Bookmark this position").fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithText(ebookTitle).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("Bookmark this position").assertIsDisplayed()
        compose.onAllNodesWithText(ebookTitle).onFirst().assertIsDisplayed()
        compose.onNodeWithText("NOW PLAYING").assertDoesNotExist()
        org.junit.Assert.assertEquals(ebookId, activity.readAloudController.state.value.itemId)
        org.junit.Assert.assertEquals(itemId, player.playbackState.value.libraryItemId)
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
