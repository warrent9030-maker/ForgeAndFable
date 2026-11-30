package com.forgeandfable.domain.readaloud

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ReadAloudQueueTest {
    @get:Rule
    val temp = TemporaryFolder()

    @Test
    fun aSentenceStillSynthesisingWaits() {
        val queue = ReadAloudQueue().apply { reset(chunkCount = 3) }

        assertEquals(SpeechStep.Wait, queue.step())
        assertEquals(0, queue.index)
    }

    @Test
    fun aFailedSynthesisStopsTheRunInsteadOfAdvancing() {
        val queue = ReadAloudQueue().apply {
            reset(chunkCount = 3)
            synthesized(0, null) // the engine could not speak the first sentence
        }

        assertEquals(SpeechStep.Failed, queue.step())
        // The position stays on the sentence that failed, so the reader's place
        // is where they were rather than at the end of the book.
        assertEquals(0, queue.index)
    }

    @Test
    fun aFailureInTheMiddleStopsAfterTheSentenceThatPlayed() {
        val queue = ReadAloudQueue().apply {
            reset(chunkCount = 3)
            synthesized(0, audio(0))
            synthesized(1, null)
        }

        val first = queue.step()
        assertTrue(first is SpeechStep.Play)
        assertEquals(SpeechStep.Failed, queue.completed())
        assertEquals(1, queue.index)
    }

    @Test
    fun onlyPlayedSpeechReachesTheEndOfTheChapter() {
        val queue = ReadAloudQueue().apply {
            reset(chunkCount = 2)
            synthesized(0, audio(0))
            synthesized(1, audio(1))
        }

        assertEquals(0, (queue.step() as SpeechStep.Play).index)
        assertEquals(1, (queue.completed() as SpeechStep.Play).index)
        assertEquals(SpeechStep.ChapterEnd, queue.completed())
    }

    @Test
    fun jumpingKeepsThePositionAndDropsQueuedAudio() {
        val queue = ReadAloudQueue().apply {
            reset(chunkCount = 4)
            synthesized(2, audio(2))
            startAt(2)
        }

        assertEquals(2, queue.index)
        assertTrue(queue.step() is SpeechStep.Play)

        queue.synthesized(3, audio(3))
        queue.abandon()

        assertEquals(SpeechStep.Wait, queue.step())
        assertEquals(2, queue.index)
    }

    @Test
    fun startingAtTheLastSentenceEndsTheChapterAfterItPlays() {
        val queue = ReadAloudQueue().apply {
            reset(chunkCount = 2)
            startAt(1)
            synthesized(1, audio(1))
        }

        assertTrue(queue.step() is SpeechStep.Play)
        assertEquals(SpeechStep.ChapterEnd, queue.completed())
    }

    private fun audio(index: Int): File = temp.newFile("$index.wav").apply { writeBytes(byteArrayOf(index.toByte())) }
}
