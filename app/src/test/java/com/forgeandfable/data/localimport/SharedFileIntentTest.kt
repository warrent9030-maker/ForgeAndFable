package com.forgeandfable.data.localimport

import com.forgeandfable.domain.model.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedFileIntentTest {
    private val epub = "content://com.android.externalstorage.documents/document/primary%3ADownload%2Falice.epub"
    private val part1 = "content://media/external/audio/media/41"
    private val part2 = "content://media/external/audio/media/42"

    @Test
    fun viewImportsItsDataUri() {
        assertEquals(
            SharedFileRequest.Import(listOf(epub)),
            SharedFileIntent.parse(SharedFileIntent.ACTION_VIEW, epub, emptyList()),
        )
    }

    @Test
    fun sendImportsItsStream() {
        assertEquals(
            SharedFileRequest.Import(listOf(epub)),
            SharedFileIntent.parse(SharedFileIntent.ACTION_SEND, null, listOf(epub)),
        )
    }

    /** SEND_MULTIPLE lists the stream extras and the ClipData copies of them; each file is imported once. */
    @Test
    fun sendMultipleImportsEveryFileOnce() {
        assertEquals(
            SharedFileRequest.Import(listOf(part1, part2)),
            SharedFileIntent.parse(SharedFileIntent.ACTION_SEND_MULTIPLE, null, listOf(part1, part2, part1, " $part2 ")),
        )
    }

    @Test
    fun missingExtraIsRejectedWithAMessage() {
        val send = SharedFileIntent.parse(SharedFileIntent.ACTION_SEND, null, emptyList())
        val view = SharedFileIntent.parse(SharedFileIntent.ACTION_VIEW, null, emptyList())

        assertTrue(send is SharedFileRequest.Rejected)
        assertTrue(view is SharedFileRequest.Rejected)
        assertTrue((send as SharedFileRequest.Rejected).message.contains("didn't share a file"))
    }

    @Test
    fun webLinksAreNeverTreatedAsFiles() {
        val result = SharedFileIntent.parse(SharedFileIntent.ACTION_SEND, null, listOf("https://example.com/book.epub"))

        assertTrue(result is SharedFileRequest.Rejected)
        assertTrue((result as SharedFileRequest.Rejected).message.contains("web link"))
        // A web link beside a real file is dropped, the file kept.
        assertEquals(
            SharedFileRequest.Import(listOf(epub)),
            SharedFileIntent.parse(SharedFileIntent.ACTION_SEND_MULTIPLE, null, listOf("http://x/y.mp3", epub)),
        )
    }

    @Test
    fun otherIntentsAreNotFileRequests() {
        assertEquals(SharedFileRequest.None, SharedFileIntent.parse("android.intent.action.MAIN", null, emptyList()))
        assertEquals(SharedFileRequest.None, SharedFileIntent.parse(null, null, emptyList()))
    }

    @Test
    fun tooManyFilesAreRejected() {
        val many = (1..SharedFileIntent.MAX_FILES + 1).map { "content://media/external/audio/media/$it" }

        assertTrue(SharedFileIntent.parse(SharedFileIntent.ACTION_SEND_MULTIPLE, null, many) is SharedFileRequest.Rejected)
    }

    @Test
    fun formatComesFromTheNameThenTheMimeType() {
        assertEquals(MediaFormat.EPUB, SharedFileIntent.formatFor("alice.epub", "application/octet-stream"))
        assertEquals(MediaFormat.AZW3, SharedFileIntent.formatFor("book.azw3", null))
        assertEquals(MediaFormat.M4B, SharedFileIntent.formatFor("Part 1.m4b", "audio/mp4"))
        assertEquals(MediaFormat.MP3, SharedFileIntent.formatFor("41", "audio/mpeg"))
        assertEquals(MediaFormat.PDF, SharedFileIntent.formatFor("download", "application/pdf"))
        // octet-stream with no telling name is not guessed at.
        assertNull(SharedFileIntent.formatFor("download", "application/octet-stream"))
        assertNull(SharedFileIntent.formatFor("notes.docx", "application/vnd.openxmlformats"))
        assertTrue(SharedFileIntent.unsupportedMessage("notes.docx").startsWith("notes.docx isn't a supported book"))
    }

    @Test
    fun fileUrisInsideTheAppsOwnDataAreRefused() {
        val dataDir = "/data/user/0/com.forgeandfable"

        assertFalse(SharedFileIntent.isAllowedFilePath("/data/user/0/com.forgeandfable/databases/forge_and_fable.db", dataDir))
        assertFalse(SharedFileIntent.isAllowedFilePath("/data/user/0/com.forgeandfable", dataDir))
        assertTrue(SharedFileIntent.isAllowedFilePath("/storage/emulated/0/Download/alice.epub", dataDir))
        // A sibling package sharing the prefix is not inside our directory.
        assertTrue(SharedFileIntent.isAllowedFilePath("/data/user/0/com.forgeandfable.other/book.epub", dataDir))
    }
}
