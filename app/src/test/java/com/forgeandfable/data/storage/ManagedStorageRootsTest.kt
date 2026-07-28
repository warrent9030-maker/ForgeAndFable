package com.forgeandfable.data.storage

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ManagedStorageRootsTest {
    @Test
    fun downloadsAndImportsUseSeparateManagedDirectories() {
        val filesDir = Files.createTempDirectory("forge-storage-roots").toFile()
        try {
            val downloads = ManagedStorageRoots.downloads(filesDir)
            val imports = ManagedStorageRoots.imports(filesDir)

            assertEquals(filesDir.resolve("downloads"), downloads)
            assertEquals(filesDir.resolve("imports"), imports)
            assertNotEquals(downloads.canonicalPath, imports.canonicalPath)
        } finally {
            filesDir.deleteRecursively()
        }
    }
}
