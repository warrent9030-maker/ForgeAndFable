package com.forgeandfable.data.repository

import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.forgeandfable.data.local.dao.ChapterDao
import com.forgeandfable.data.local.entity.ChapterEntity
import com.forgeandfable.data.metadata.AudioFileMetadata
import com.forgeandfable.data.metadata.EmbeddedChapter
import com.forgeandfable.domain.model.MediaFormat
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterRepositoryBuildChaptersTest {

    private val repo = ChapterRepository(NoOpChapterDao)

    @Test
    fun `single file with embedded chapters keeps them as-is on book timeline`() {
        val meta = AudioFileMetadata(
            durationMs = 100_000L,
            format = MediaFormat.M4B,
            chapters = listOf(
                EmbeddedChapter("Intro", 0L),
                EmbeddedChapter("The Problem", 60_000L),
                EmbeddedChapter("End", 90_000L),
            ),
        )
        val result = repo.buildBookChapters(listOf(meta))

        assertEquals(3, result.size)
        assertEquals("Intro", result[0].title)
        assertEquals(0L, result[0].startMs)
        assertEquals(60_000L, result[1].startMs)
        assertEquals(90_000L, result[2].startMs)
        // Single file: every chapter lives in part 0, offset == book start.
        result.forEach { chapter ->
            assertEquals(0, chapter.sourcePartIndex)
            assertEquals(chapter.startMs, chapter.sourceOffsetMs)
        }
    }

    @Test
    fun `multi file with no embedded chapters synthesizes one chapter per part`() {
        val perFile = listOf(
            AudioFileMetadata(durationMs = 60_000L, format = MediaFormat.MP3),
            AudioFileMetadata(durationMs = 60_000L, format = MediaFormat.MP3),
        )
        val titles = listOf("Book - 001", "Book - 002")

        val result = repo.buildBookChapters(perFile, titles)

        assertEquals(2, result.size)
        assertEquals("Book - 001", result[0].title)
        assertEquals(0L, result[0].startMs)
        assertEquals(0, result[0].sourcePartIndex)
        assertEquals(0L, result[0].sourceOffsetMs)

        assertEquals("Book - 002", result[1].title)
        assertEquals(60_000L, result[1].startMs)
        assertEquals(1, result[1].sourcePartIndex)
        assertEquals(0L, result[1].sourceOffsetMs)
    }

    @Test
    fun `multi file synthesizes Part N title when no part title given`() {
        val perFile = listOf(
            AudioFileMetadata(durationMs = 30_000L, format = MediaFormat.MP3),
            AudioFileMetadata(durationMs = 30_000L, format = MediaFormat.MP3),
        )
        val result = repo.buildBookChapters(perFile)

        assertEquals("Part 1", result[0].title)
        assertEquals("Part 2", result[1].title)
    }

    @Test
    fun `multi file offsets embedded chapters by cumulative prior duration`() {
        // Part 0 has two embedded chapters at 0 and 30s and is 60s long.
        // Part 1 has one embedded chapter at 0 and is 40s long.
        val perFile = listOf(
            AudioFileMetadata(
                durationMs = 60_000L,
                format = MediaFormat.M4B,
                chapters = listOf(
                    EmbeddedChapter("Ch 1", 0L),
                    EmbeddedChapter("Ch 2", 30_000L),
                ),
            ),
            AudioFileMetadata(
                durationMs = 40_000L,
                format = MediaFormat.M4B,
                chapters = listOf(EmbeddedChapter("Ch 3", 0L)),
            ),
        )

        val result = repo.buildBookChapters(perFile)

        assertEquals(3, result.size)
        // Part 0 chapters keep their in-file offsets.
        assertEquals("Ch 1", result[0].title)
        assertEquals(0L, result[0].startMs)
        assertEquals(0, result[0].sourcePartIndex)
        assertEquals(0L, result[0].sourceOffsetMs)

        assertEquals("Ch 2", result[1].title)
        assertEquals(30_000L, result[1].startMs)
        assertEquals(0, result[1].sourcePartIndex)
        assertEquals(30_000L, result[1].sourceOffsetMs)

        // Part 1 chapter is offset by part 0's full duration (60s).
        assertEquals("Ch 3", result[2].title)
        assertEquals(60_000L, result[2].startMs)
        assertEquals(1, result[2].sourcePartIndex)
        assertEquals(0L, result[2].sourceOffsetMs)
    }

    @Test
    fun `mixed - part with embedded chapters and part without`() {
        val perFile = listOf(
            AudioFileMetadata(
                durationMs = 60_000L,
                format = MediaFormat.M4B,
                chapters = listOf(EmbeddedChapter("A", 0L), EmbeddedChapter("B", 30_000L)),
            ),
            AudioFileMetadata(durationMs = 40_000L, format = MediaFormat.MP3), // no chapters
        )
        val titles = listOf(null, "Track 2")

        val result = repo.buildBookChapters(perFile, titles)

        assertEquals(3, result.size)
        assertEquals("A", result[0].title)
        assertEquals("B", result[1].title)
        assertEquals("Track 2", result[2].title)
        assertEquals(60_000L, result[2].startMs)
        assertEquals(1, result[2].sourcePartIndex)
    }

    @Test
    fun `empty input yields no chapters`() {
        assertTrue(repo.buildBookChapters(emptyList()).isEmpty())
    }

    @Test
    fun `results are sorted by book-wide start and de-duplicated`() {
        val meta = AudioFileMetadata(
            durationMs = 10_000L,
            format = MediaFormat.M4B,
            chapters = listOf(
                EmbeddedChapter("Duplicate", 0L),
                EmbeddedChapter("Duplicate", 0L), // same start+title -> dropped
                EmbeddedChapter("Later", 5_000L),
            ),
        )
        val result = repo.buildBookChapters(listOf(meta))
        assertEquals(2, result.size)
        assertEquals(0L, result[0].startMs)
        assertEquals(5_000L, result[1].startMs)
    }

    /** Stand-in DAO: buildBookChapters never touches the DAO, so no-ops suffice. */
    private object NoOpChapterDao : ChapterDao {
        override suspend fun getAllSync(): List<ChapterEntity> = emptyList()
        override suspend fun getForItem(itemId: Long): List<ChapterEntity> = emptyList()
        override fun observeForItem(itemId: Long): Flow<List<ChapterEntity>> = flowOf(emptyList())
        override suspend fun countForItem(itemId: Long): Int = 0
        override suspend fun insertAll(chapters: List<ChapterEntity>) = Unit
        override suspend fun deleteForItem(itemId: Long) = Unit
        override suspend fun replaceForItem(itemId: Long, chapters: List<ChapterEntity>) = Unit
    }
}
