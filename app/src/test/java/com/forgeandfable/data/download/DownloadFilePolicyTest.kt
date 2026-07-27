package com.forgeandfable.data.download

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadFilePolicyTest {
    @Test
    fun sanitizesUnsafeAndBlankNames() {
        assertEquals("Book_m4b", DownloadFilePolicy.sanitizeFileName("Book / m4b"))
        assertEquals("download", DownloadFilePolicy.sanitizeFileName("   "))
        assertEquals("download", DownloadFilePolicy.sanitizeFileName(".."))
        assertEquals("download", DownloadFilePolicy.sanitizeFileName("."))
    }

    @Test
    fun choosesSuffixWithoutOverwritingExistingFile() {
        val directory = Files.createTempDirectory("forge-download-policy").toFile()
        try {
            val existing = directory.resolve("Book.m4b").apply { writeBytes(byteArrayOf(1)) }
            val next = DownloadFilePolicy.nextAvailableTarget(directory, "Book.m4b")
            assertTrue(existing.exists())
            assertEquals("Book (2).m4b", next.name)
            assertNotEquals(existing.absolutePath, next.absolutePath)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun emptyAndMissingFilesAreNotValidCompletedDownloads() {
        val directory = Files.createTempDirectory("forge-download-policy").toFile()
        try {
            val empty = directory.resolve("empty.m4b").apply { createNewFile() }
            assertFalse(DownloadFilePolicy.isValidCompletedFile(empty))
            assertFalse(DownloadFilePolicy.isValidCompletedFile(directory.resolve("missing.m4b")))
            val complete = directory.resolve("complete.m4b").apply { writeBytes(byteArrayOf(1, 2)) }
            assertTrue(DownloadFilePolicy.isValidCompletedFile(complete))
        } finally {
            directory.deleteRecursively()
        }
    }
}
