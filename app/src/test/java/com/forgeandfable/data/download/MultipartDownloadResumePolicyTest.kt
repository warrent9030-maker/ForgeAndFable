package com.forgeandfable.data.download

import com.forgeandfable.data.repository.DebridAudioPart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class MultipartDownloadResumePolicyTest {
    @Test
    fun reconcileKeepsOnlyExistingManagedNonEmptyParts() {
        val root = createTempDirectory("multipart-resume").toFile()
        try {
            val complete = File(root, "part-1.mp3").apply { writeText("audio") }
            val outside = createTempDirectory("outside").resolve("part-2.mp3").toFile().apply { writeText("audio") }
            val remote = listOf(
                DebridAudioPart(id = 1, displayName = "Part 1.mp3"),
                DebridAudioPart(id = 2, displayName = "Part 2.mp3"),
            )
            val saved = listOf(
                remote[0].copy(localPath = complete.absolutePath),
                remote[1].copy(localPath = outside.absolutePath),
            )

            val result = MultipartDownloadResumePolicy.reconcile(remote, saved, root)

            assertEquals(1, result.completedCount)
            assertEquals(complete.absolutePath, result.parts[0].localPath)
            assertNull(result.parts[1].localPath)
            assertTrue(!result.isComplete)
        } finally {
            root.deleteRecursively()
        }
    }
}
