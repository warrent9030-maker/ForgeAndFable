package com.forgeandfable.ui.screens.reader

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.forgeandfable.data.local.AppDatabase
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.repository.ChapterRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.epub.EpubLibParser
import com.forgeandfable.domain.epub.ReaderCssProvider
import com.forgeandfable.domain.mobi.Mobi6Parser
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.SnackbarController
import com.forgeandfable.domain.pdf.PdfPageRenderer
import com.forgeandfable.domain.player.BedtimeSleepTimer
import com.forgeandfable.domain.player.EqualizerPreferences
import com.forgeandfable.domain.player.ForgePlayerManager
import com.forgeandfable.domain.player.PlaybackControlPreferences
import com.forgeandfable.domain.player.PlaybackDescriptorStore
import com.forgeandfable.domain.player.VolumeBoostPreferences
import com.forgeandfable.domain.readaloud.ReadAloudController
import com.forgeandfable.domain.readaloud.ReadAloudPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Drives the real [ReaderScreen] and [ReaderViewModel] on a device against an
 * in-memory Room database and books written to app storage, so opening,
 * paging, resuming, bookmarking, contents, search and the error path run
 * through the same parser, renderer and WebView the app uses.
 */
@RunWith(AndroidJUnit4::class)
class ReaderFlowsInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repository: LibraryRepository
    private lateinit var bookDir: File
    private val viewModelStore = ViewModelStore()
    private var playerManager: ForgePlayerManager? = null
    private var backPresses = 0

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LibraryRepository(
            libraryItemDao = db.libraryItemDao(),
            progressDao = db.progressDao(),
            collectionDao = db.collectionDao(),
            bookmarkDao = db.bookmarkDao(),
            listeningPositionHistoryDao = db.listeningPositionHistoryDao(),
            chapterDao = db.chapterDao(),
        )
        bookDir = File(context.filesDir, "reader-flows-test").apply {
            deleteRecursively()
            mkdirs()
        }
    }

    @After
    fun tearDown() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModelStore.clear()
            playerManager?.release()
            playerManager = null
        }
        db.close()
        bookDir.deleteRecursively()
    }

    @Test
    fun epubOpensAtFirstChapterAndPagesBetweenChapters() {
        val itemId = insertBook(MediaFormat.EPUB, writeEpub())
        openReader(itemId)

        awaitText("Chapter 1 of 3")
        awaitText("The Forge", substring = true)
        composeRule.onNodeWithContentDescription("Previous").assertIsNotEnabled()

        composeRule.onNodeWithContentDescription("Next").performClick()
        awaitText("Chapter 2 of 3")
        composeRule.onNodeWithContentDescription("Previous").assertIsEnabled()

        composeRule.onNodeWithContentDescription("Next").performClick()
        awaitText("Chapter 3 of 3")
        awaitProgress(itemId) { it.chapterIndex == 2 && it.currentChapter == "The Fable" }
        composeRule.onNodeWithContentDescription("Next").assertIsNotEnabled()

        composeRule.onNodeWithContentDescription("Previous").performClick()
        awaitText("Chapter 2 of 3")
        awaitProgress(itemId) { it.chapterIndex == 1 && it.currentChapter == "The Anvil" }
    }

    @Test
    fun epubResumesAtSavedChapter() {
        val itemId = insertBook(MediaFormat.EPUB, writeEpub())
        runBlocking {
            repository.saveProgress(itemId = itemId, progress = 0.7, chapterIndex = 2, currentChapter = "The Fable")
        }
        openReader(itemId)

        awaitText("Chapter 3 of 3")
        awaitText("The Fable", substring = true)
        composeRule.onNodeWithContentDescription("Next").assertIsNotEnabled()
    }

    @Test
    fun bookmarkIsSavedAtTheOpenChapter() {
        val itemId = insertBook(MediaFormat.EPUB, writeEpub())
        openReader(itemId)
        awaitText("Chapter 1 of 3")
        composeRule.onNodeWithContentDescription("Next").performClick()
        awaitText("Chapter 2 of 3")

        composeRule.onNodeWithContentDescription("Bookmark this position").performClick()

        val bookmark = awaitValue { db.bookmarkDao().observeBookmarks(itemId).first().singleOrNull() }
        assertEquals(1, bookmark.chapterIndex)
        assertEquals("The Anvil", bookmark.label)

        composeRule.onNodeWithContentDescription("Bookmarks and notes").performClick()
        awaitText("Bookmarks & Notes")
        awaitText("1 bookmarks")
        composeRule.waitUntil(TIMEOUT_MS) {
            composeRule.onAllNodes(hasText("The Anvil")).fetchSemanticsNodes().size == 2
        }
    }

    @Test
    fun contentsSheetJumpsToTheChosenChapter() {
        val itemId = insertBook(MediaFormat.EPUB, writeEpub())
        openReader(itemId)
        awaitText("Chapter 1 of 3")

        composeRule.onNodeWithContentDescription("Contents and search").performClick()
        composeRule.waitUntil(TIMEOUT_MS) {
            composeRule.onAllNodes(hasClickLabel("Go to The Fable")).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(hasClickLabel("Go to The Fable")).performClick()

        awaitText("Chapter 3 of 3")
        awaitProgress(itemId) { it.chapterIndex == 2 }
    }

    @Test
    fun searchFindsTextInAnotherChapterAndOpensIt() {
        val itemId = insertBook(MediaFormat.EPUB, writeEpub())
        openReader(itemId)
        awaitText("Chapter 1 of 3")

        composeRule.onNodeWithContentDescription("Contents and search").performClick()
        awaitText("Search")
        composeRule.onNodeWithText("Search").performClick()
        composeRule.onNode(hasSetTextAction()).performTextInput("quenched")
        composeRule.waitUntil(TIMEOUT_MS) {
            composeRule.onAllNodes(hasClickLabel("Open this match")).fetchSemanticsNodes().size == 1
        }
        composeRule.onNode(hasClickLabel("Open this match")).performClick()

        awaitText("Chapter 2 of 3")
    }

    @Test
    fun fontSizeChangeIsPersisted() {
        val itemId = insertBook(MediaFormat.EPUB, writeEpub())
        openReader(itemId)
        awaitText("Chapter 1 of 3")
        val before = runBlocking { db.userSettingsDao().get()?.fontSize } ?: 16
        awaitText("$before pt")

        composeRule.onNodeWithContentDescription("Larger text").performClick()

        awaitText("${before + 1} pt")
        assertEquals(before + 1, awaitValue { db.userSettingsDao().get()?.fontSize?.takeIf { it == before + 1 } })
    }

    @Test
    fun pdfPagesForwardAndBackAndSavesThePage() {
        val itemId = insertBook(MediaFormat.PDF, writePdf(pages = 3))
        openReader(itemId)

        awaitText("Page 1 of 3")
        composeRule.onNodeWithContentDescription("Previous").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Next").performClick()
        awaitText("Page 2 of 3")
        awaitProgress(itemId) { it.currentPage == 2 }

        composeRule.onNodeWithContentDescription("Next").performClick()
        awaitText("Page 3 of 3")
        composeRule.onNodeWithContentDescription("Next").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Previous").performClick()
        awaitText("Page 2 of 3")
    }

    @Test
    fun pdfResumesAtSavedPage() {
        val itemId = insertBook(MediaFormat.PDF, writePdf(pages = 4))
        runBlocking { repository.saveProgress(itemId = itemId, progress = 0.75, currentPage = 3) }
        openReader(itemId)

        awaitText("Page 3 of 4")
    }

    @Test
    fun missingEpubShowsErrorAndGoBackLeavesTheReader() {
        val itemId = insertBook(MediaFormat.EPUB, File(bookDir, "gone.epub"))
        openReader(itemId)

        awaitText("The downloaded EPUB file is missing or unreadable.")
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
        composeRule.onNodeWithText("Go back").performClick()
        composeRule.runOnIdle { assertEquals(1, backPresses) }
    }

    @Test
    fun damagedEpubShowsParseError() {
        val file = File(bookDir, "damaged.epub").apply { writeText("not a zip") }
        val itemId = insertBook(MediaFormat.EPUB, file)
        openReader(itemId)

        awaitText("This file is not a valid EPUB.")
        awaitText("Go back")
        composeRule.onNodeWithText("Chapter 1 of", substring = true).assertDoesNotExist()
    }

    private fun hasClickLabel(label: String) = SemanticsMatcher("click label $label") {
        SemanticsActions.OnClick in it.config && it.config[SemanticsActions.OnClick].label == label
    }

    private fun openReader(itemId: Long) {
        var viewModel: ReaderViewModel? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            viewModel = ViewModelProvider(viewModelStore, ReaderViewModelFactory(itemId))[ReaderViewModel::class.java]
        }
        composeRule.setContent {
            ReaderScreen(viewModel = viewModel!!, onNavigateBack = { backPresses++ })
        }
    }

    private inner class ReaderViewModelFactory(private val itemId: Long) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            val bedtime = BedtimeSleepTimer(context)
            val player = ForgePlayerManager(
                context = context,
                userSettingsDao = db.userSettingsDao(),
                playbackSpeedOverrideDao = db.playbackSpeedOverrideDao(),
                listeningSessionDao = db.listeningSessionDao(),
                chapterRepository = ChapterRepository(db.chapterDao()),
                playbackControlPreferences = PlaybackControlPreferences(context),
                libraryRepository = repository,
                playbackDescriptorStore = PlaybackDescriptorStore(context),
                volumeBoostPreferences = VolumeBoostPreferences(context),
                bedtimeSleepTimer = bedtime,
                equalizerPreferences = EqualizerPreferences(context),
            )
            playerManager = player
            return ReaderViewModel(
                savedStateHandle = SavedStateHandle(mapOf("itemId" to itemId)),
                libraryRepository = repository,
                userSettingsDao = db.userSettingsDao(),
                epubParser = EpubLibParser(),
                mobiParser = Mobi6Parser(context.filesDir),
                readerCssProvider = ReaderCssProvider(),
                pdfPageRenderer = PdfPageRenderer(),
                snackbarController = SnackbarController(),
                readAloudController = ReadAloudController(
                    context = context,
                    libraryRepository = repository,
                    playerManager = player,
                    preferences = ReadAloudPreferences(context),
                    bedtimeSleepTimer = bedtime,
                ),
                playerManager = player,
                appContext = context,
            ) as T
        }
    }

    private fun insertBook(format: MediaFormat, file: File): Long = runBlocking {
        db.libraryItemDao().insert(
            LibraryItemEntity(
                title = "Forge Test Book",
                author = "Test Author",
                mediaType = MediaType.EBOOK,
                format = format,
                source = ContentSource.LOCAL,
                sourceId = "reader-flows-${file.name}",
                localFilePath = file.absolutePath,
            ),
        )
    }

    private fun awaitText(text: String, substring: Boolean = false) {
        composeRule.waitUntil(TIMEOUT_MS) {
            composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun awaitProgress(itemId: Long, predicate: (ProgressEntity) -> Boolean) {
        awaitValue { repository.getProgress(itemId)?.takeIf(predicate) }
    }

    private fun <T : Any> awaitValue(read: suspend () -> T?): T {
        val deadline = System.currentTimeMillis() + TIMEOUT_MS
        while (true) {
            runBlocking { read() }?.let { return it }
            assertTrue("timed out", System.currentTimeMillis() < deadline)
            composeRule.waitForIdle()
            Thread.sleep(50)
        }
    }

    private fun writeEpub(): File {
        val chapters = listOf(
            "The Forge" to "Iron is heated until it glows.",
            "The Anvil" to "The blade is hammered and then quenched in oil.",
            "The Fable" to "Every smith has a story to tell.",
        )
        val file = File(bookDir, "forge.epub")
        ZipOutputStream(file.outputStream()).use { zip ->
            val mimetype = "application/epub+zip".toByteArray()
            zip.putNextEntry(
                ZipEntry("mimetype").apply {
                    method = ZipEntry.STORED
                    size = mimetype.size.toLong()
                    crc = CRC32().apply { update(mimetype) }.value
                },
            )
            zip.write(mimetype)
            zip.closeEntry()
            zip.text(
                "META-INF/container.xml",
                """<?xml version="1.0"?>
                <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
                  <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
                </container>""",
            )
            val manifest = chapters.indices.joinToString("\n") {
                """<item id="c$it" href="c$it.xhtml" media-type="application/xhtml+xml"/>"""
            }
            val spine = chapters.indices.joinToString("\n") { """<itemref idref="c$it"/>""" }
            zip.text(
                "OEBPS/content.opf",
                """<?xml version="1.0" encoding="UTF-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:identifier id="id">reader-flows-test</dc:identifier>
                    <dc:title>Forge Test Book</dc:title>
                    <dc:language>en</dc:language>
                  </metadata>
                  <manifest>
                    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
                    $manifest
                  </manifest>
                  <spine>$spine</spine>
                </package>""",
            )
            val navItems = chapters.withIndex().joinToString("\n") { (i, c) ->
                """<li><a href="c$i.xhtml">${c.first}</a></li>"""
            }
            zip.text(
                "OEBPS/nav.xhtml",
                """<?xml version="1.0" encoding="UTF-8"?>
                <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
                  <head><title>Contents</title></head>
                  <body><nav epub:type="toc"><ol>$navItems</ol></nav></body>
                </html>""",
            )
            chapters.forEachIndexed { i, (title, body) ->
                zip.text(
                    "OEBPS/c$i.xhtml",
                    """<?xml version="1.0" encoding="UTF-8"?>
                    <html xmlns="http://www.w3.org/1999/xhtml">
                      <head><title>$title</title></head>
                      <body><h1>$title</h1><p>$body</p></body>
                    </html>""",
                )
            }
        }
        return file
    }

    private fun ZipOutputStream.text(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.trimIndent().toByteArray())
        closeEntry()
    }

    private fun writePdf(pages: Int): File {
        val file = File(bookDir, "forge-$pages.pdf")
        val document = PdfDocument()
        val paint = Paint().apply { color = Color.BLACK; textSize = 24f }
        repeat(pages) { index ->
            val page = document.startPage(PdfDocument.PageInfo.Builder(300, 400, index + 1).create())
            page.canvas.drawText("Page ${index + 1}", 40f, 80f, paint)
            document.finishPage(page)
        }
        file.outputStream().use(document::writeTo)
        document.close()
        return file
    }

    private companion object {
        const val TIMEOUT_MS = 15_000L
    }
}
