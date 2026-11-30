package com.forgeandfable.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** WAR-48: a library of imported files reported "0 B used". */
class ManagedStorageBytesTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun importedOnlyLibraryCountsItsFiles() {
        val filesDir = temp.newFolder("files")
        write(ManagedStorageRoots.imports(filesDir), "book.m4b", 6_200)
        write(ManagedStorageRoots.imports(filesDir), "nested/paper.pdf", 1_200)

        assertEquals(7_400L, ManagedStorageRoots.bookBytes(filesDir))
        assertEquals(0L, ManagedStorageRoots.bytesUnder(ManagedStorageRoots.downloads(filesDir)))
    }

    @Test
    fun downloadsAndImportsAddUpButArtworkDoesNot() {
        val filesDir = temp.newFolder("files")
        write(ManagedStorageRoots.downloads(filesDir), "a.epub", 500)
        write(ManagedStorageRoots.imports(filesDir), "b.epub", 300)
        write(ManagedStorageRoots.artwork(filesDir), "cover.jpg", 9_000)

        assertEquals(800L, ManagedStorageRoots.bookBytes(filesDir))
    }

    @Test
    fun importedBooksAreRecognisedSoTheyAreNeverOfferedForDeletion() {
        // lens ux-2026-10-29-1: the storage list deleted imports in one tap.
        val filesDir = temp.newFolder("files")
        val pdf = write(ManagedStorageRoots.imports(filesDir), "paper.pdf", 100)
        val download = write(ManagedStorageRoots.downloads(filesDir), "a.m4b", 100)

        assertTrue(ManagedStorageRoots.isImported(listOf(pdf.path), filesDir))
        assertFalse(ManagedStorageRoots.isImported(listOf(download.path), filesDir))
        assertFalse(ManagedStorageRoots.isImported(listOf(pdf.path, download.path), filesDir))
        assertFalse(ManagedStorageRoots.isImported(emptyList(), filesDir))
        // A path that only looks like it is under imports/ after "..".
        assertFalse(
            ManagedStorageRoots.isImported(
                listOf(File(ManagedStorageRoots.imports(filesDir), "../downloads/a.m4b").path),
                filesDir,
            ),
        )
    }

    private fun write(root: File, name: String, size: Int): File =
        File(root, name).apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(size))
        }

    /** Lens ux-2026-10-30-4: a second copy of a downloaded book sat in downloads/, counted but never listed. */
    @Test
    fun filesNoBookPointsAtAreUnlinkedButTransfersAndLinkedFilesAreNot() {
        val filesDir = temp.newFolder("files")
        val downloads = ManagedStorageRoots.downloads(filesDir)
        val linked = write(downloads, "Alice_Book_1.m4b", 800)
        val copy = write(downloads, "Alice_Book_1 (2).m4b", 800)
        val part = write(downloads, "torbox/part-2.mp3", 300)
        write(downloads, ".Alice_Book_2.m4b.1234.part", 50)

        val unlinked = ManagedStorageRoots.unlinkedDownloads(filesDir, listOf(linked.path, part.path))

        assertEquals(listOf(copy.canonicalPath), unlinked.map { it.canonicalPath })
        assertTrue(ManagedStorageRoots.unlinkedDownloads(filesDir, listOf(linked.path, copy.path, part.path)).isEmpty())
    }
}
