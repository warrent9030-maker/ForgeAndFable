package com.forgeandfable.data.localimport

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalImportFilePolicyTest {
    @Test
    fun partialNameIsHiddenRandomizedAndPreservesPartMarker() {
        val directory = Files.createTempDirectory("forge-import-policy").toFile()
        try {
            val first = LocalImportFilePolicy.newPartialFile(directory, "Book.m4b")
            val second = LocalImportFilePolicy.newPartialFile(directory, "Book.m4b")

            assertTrue(first.name.startsWith(".Book.m4b."))
            assertTrue(first.name.endsWith(".part"))
            assertNotEquals(first.name, second.name)
            assertFalse(first.exists())
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun commitMovesPartialToUniqueVisibleFinalTarget() {
        val directory = Files.createTempDirectory("forge-import-policy").toFile()
        try {
            directory.resolve("Book.m4b").writeText("legacy")
            val partial = LocalImportFilePolicy.newPartialFile(directory, "Book.m4b")
            partial.writeText("imported")

            val committed = LocalImportFilePolicy.commitAtomically(partial, directory, "Book.m4b")

            assertEquals("Book-1.m4b", committed.name)
            assertEquals("imported", committed.readText())
            assertEquals("legacy", directory.resolve("Book.m4b").readText())
            assertFalse(partial.exists())
            assertTrue(directory.listFiles().orEmpty().none(LocalImportFilePolicy::isImportPartial))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun staleCleanupRemovesOnlyHiddenImportPartials() {
        val directory = Files.createTempDirectory("forge-import-policy").toFile()
        try {
            directory.resolve(".Book.random.part").writeText("partial")
            directory.resolve("Book.m4b").writeText("complete")
            directory.resolve("notes.part").writeText("user file")
            directory.resolve(".hidden.txt").writeText("hidden final")

            assertEquals(1, LocalImportFilePolicy.cleanUpStalePartials(directory))
            assertFalse(directory.resolve(".Book.random.part").exists())
            assertTrue(directory.resolve("Book.m4b").exists())
            assertTrue(directory.resolve("notes.part").exists())
            assertTrue(directory.resolve(".hidden.txt").exists())
        } finally {
            directory.deleteRecursively()
        }
    }
}
