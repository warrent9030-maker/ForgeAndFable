package com.forgeandfable.data.download

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ManagedDownloadCleanupTest {
    @Test
    fun removesSingleAndMultipartFilesInsideManagedDirectory() {
        val root = Files.createTempDirectory("forge-cleanup").toFile()
        try {
            val first = root.resolve("part1.mp3").apply { writeText("one") }
            val second = root.resolve("part2.mp3").apply { writeText("two") }
            val item = item(
                localPath = first.absolutePath,
                partPaths = com.forgeandfable.data.repository.DebridAudioParts.encodeLocalPaths(
                    listOf(first.absolutePath, second.absolutePath),
                ),
            )

            assertEquals(2, ManagedDownloadCleanup.deleteFilesForItem(item, root))
            assertFalse(first.exists())
            assertFalse(second.exists())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun neverDeletesImportedFileOutsideManagedDirectory() {
        val parent = Files.createTempDirectory("forge-cleanup-scope").toFile()
        val root = parent.resolve("downloads").apply { mkdirs() }
        val imported = parent.resolve("user-owned.m4b").apply { writeText("audio") }
        try {
            assertEquals(0, ManagedDownloadCleanup.deleteFilesForItem(item(imported.absolutePath), root))
            assertTrue(imported.exists())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun removesImportedCopiesWhenTheImportsDirectoryIsManaged() {
        val parent = Files.createTempDirectory("forge-cleanup-imports").toFile()
        val downloads = parent.resolve("downloads").apply { mkdirs() }
        val imports = parent.resolve("imports").apply { mkdirs() }
        val first = imports.resolve("book-01.mp3").apply { writeText("one") }
        val second = imports.resolve("book-02.mp3").apply { writeText("two") }
        val outside = parent.resolve("user-owned.m4b").apply { writeText("audio") }
        try {
            val item = item(
                localPath = first.absolutePath,
                partPaths = com.forgeandfable.data.repository.DebridAudioParts.encodeLocalPaths(
                    listOf(first.absolutePath, second.absolutePath, outside.absolutePath),
                ),
            )

            assertEquals(2, ManagedDownloadCleanup.deleteFilesForItem(item, listOf(downloads, imports)))
            assertFalse(first.exists())
            assertFalse(second.exists())
            assertTrue(outside.exists())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun canonicalPathCheckRejectsTraversalOutsideManagedDirectory() {
        val parent = Files.createTempDirectory("forge-cleanup-traversal").toFile()
        val root = parent.resolve("downloads").apply { mkdirs() }
        val outside = parent.resolve("outside.m4b").apply { writeText("audio") }
        try {
            val traversal = root.resolve("../outside.m4b").path
            assertEquals(0, ManagedDownloadCleanup.deleteFilesForItem(item(traversal), root))
            assertTrue(outside.exists())
        } finally {
            parent.deleteRecursively()
        }
    }

    @Test
    fun multipartRollbackDeletesOnlyCompletedPathsInsideManagedDirectory() {
        val parent = Files.createTempDirectory("forge-cleanup-rollback").toFile()
        val root = parent.resolve("downloads").apply { mkdirs() }
        val completedPart = root.resolve("part1.mp3").apply { writeText("audio") }
        val imported = parent.resolve("imported.mp3").apply { writeText("user-audio") }
        try {
            assertEquals(
                1,
                ManagedDownloadCleanup.deleteManagedPaths(
                    listOf(completedPart.absolutePath, imported.absolutePath),
                    root,
                ),
            )
            assertFalse(completedPart.exists())
            assertTrue(imported.exists())
        } finally {
            parent.deleteRecursively()
        }
    }

    private fun item(localPath: String, partPaths: String? = null): LibraryItemEntity =
        LibraryItemEntity(
            title = "Book",
            author = "Author",
            mediaType = MediaType.AUDIOBOOK,
            format = MediaFormat.M4B,
            source = ContentSource.LOCAL,
            localFilePath = localPath,
            localPartPaths = partPaths,
        )
}
