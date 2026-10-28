package com.forgeandfable.data.storage

import org.junit.Assert.assertEquals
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

    private fun write(root: File, name: String, size: Int) {
        File(root, name).apply { parentFile?.mkdirs() }.writeBytes(ByteArray(size))
    }
}
