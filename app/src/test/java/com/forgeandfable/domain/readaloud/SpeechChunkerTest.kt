package com.forgeandfable.domain.readaloud

import com.forgeandfable.domain.reader.BookSearch
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechChunkerTest {
    private fun spoken(text: String, chunks: List<SpeechChunk>) = chunks.map { text.substring(it.start, it.end) }

    @Test
    fun splitsIntoSentencesWithOffsetsIntoTheOriginalText() {
        val text = "  Alice was beginning to get very tired.   She had peeped into the book her sister was reading.\n"
        val chunks = SpeechChunker.chunk(text, Locale.ENGLISH)

        assertEquals(
            listOf(
                "Alice was beginning to get very tired.",
                "She had peeped into the book her sister was reading.",
            ),
            spoken(text, chunks),
        )
    }

    @Test
    fun shortSentencesJoinTheNextSoTheyAreNotSpokenAlone() {
        val text = "Oh! Oh dear! I shall be too late, said the White Rabbit to itself."
        val chunks = SpeechChunker.chunk(text, Locale.ENGLISH)

        assertEquals(listOf(text), spoken(text, chunks))
    }

    @Test
    fun trailingShortSentenceJoinsThePreviousOne() {
        val text = "The Rabbit took a watch out of its waistcoat-pocket. Then hurried on."
        val chunks = SpeechChunker.chunk(text, Locale.ENGLISH)

        assertEquals(listOf(text), spoken(text, chunks))
    }

    /** Source line breaks inside a paragraph are formatting, not the end of a sentence. */
    @Test
    fun lineBreaksInsideASentenceDoNotSplitIt() {
        val text = "the March Hare went \"Sh! sh!\" and the Dormouse sulkily remarked, \"If you can't\n" +
            "be civil, you'd better finish the story for yourself.\""
        val chunks = SpeechChunker.chunk(text, Locale.ENGLISH)

        assertTrue(spoken(text, chunks).last().startsWith("sh!\" and the Dormouse"))
        assertTrue(spoken(text, chunks).last().endsWith("for yourself.\""))
    }

    /** Paragraph and heading boundaries end an utterance even without punctuation. */
    @Test
    fun blockBreaksFromMarkupSeparateHeadingsAndParagraphs() {
        val chapter = BookSearch.chapterTextWithBreaks(
            "<body><h2>CHAPTER VII.<br/>\nA Mad Tea-Party</h2>\n<p>There was a table set out under a tree\n" +
                "in front of the house.</p><p>The table was a large one.</p></body>",
        )
        val sentences = spoken(chapter.text, SpeechChunker.chunk(chapter.text, Locale.ENGLISH, blockBreaks = chapter.blockBreaks))

        assertEquals(
            listOf(
                "CHAPTER VII.",
                "A Mad Tea-Party",
                "There was a table set out under a tree\nin front of the house.",
                "The table was a large one.",
            ),
            sentences,
        )
    }

    @Test
    fun overlongSentencesSplitAtSpacesWithinTheLimit() {
        val text = ("word ".repeat(120)).trim() + "."
        val chunks = SpeechChunker.chunk(text, Locale.ENGLISH, maxChars = 100)

        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.end - it.start <= 100 })
        assertTrue(spoken(text, chunks).none { it.startsWith(" ") || it.endsWith(" ") || it.contains("wor ") })
        // Nothing is dropped: the pieces cover every word.
        assertEquals(text.split(' ').size, spoken(text, chunks).sumOf { it.split(' ').size })
    }

    @Test
    fun blankTextHasNothingToSay() {
        assertTrue(SpeechChunker.chunk("   \n\t ", Locale.ENGLISH).isEmpty())
    }

    @Test
    fun chunkIndexAtFindsTheSentenceContainingAnOffset() {
        val chunks = listOf(SpeechChunk(0, 40), SpeechChunk(41, 90), SpeechChunk(92, 130))

        assertEquals(0, SpeechChunker.chunkIndexAt(chunks, 0))
        assertEquals(0, SpeechChunker.chunkIndexAt(chunks, 39))
        // A gap between sentences belongs to the next one.
        assertEquals(1, SpeechChunker.chunkIndexAt(chunks, 40))
        assertEquals(2, SpeechChunker.chunkIndexAt(chunks, 91))
        assertEquals(2, SpeechChunker.chunkIndexAt(chunks, 10_000))
        assertEquals(-1, SpeechChunker.chunkIndexAt(emptyList(), 5))
    }

    @Test
    fun chapterFractionMapsASentenceToReadingProgress() {
        assertEquals(0.0, SpeechChunker.chapterFraction(SpeechChunk(0, 10), 200), 1e-9)
        assertEquals(0.5, SpeechChunker.chapterFraction(SpeechChunk(100, 120), 200), 1e-9)
        assertEquals(0.0, SpeechChunker.chapterFraction(null, 200), 1e-9)
        assertEquals(0.0, SpeechChunker.chapterFraction(SpeechChunk(5, 9), 0), 1e-9)
    }

    /** Offsets come from the same chapter text the reader page shows, so markup never shifts them. */
    @Test
    fun offsetsIndexTheChapterTextBuiltFromHtml() {
        val text = BookSearch.chapterText(
            "<html><body><h1>Chapter I</h1><p>Down the <i>Rabbit</i>-Hole went Alice, after it.</p>" +
                "<p>In another moment down went Alice &amp; the cat.</p></body></html>",
        )
        val sentences = spoken(text, SpeechChunker.chunk(text, Locale.ENGLISH))

        assertTrue(sentences.any { it.contains("Down the Rabbit-Hole went Alice, after it.") })
        assertTrue(sentences.last().endsWith("Alice & the cat."))
    }

    @Test
    fun speechRateIsClampedAndCyclesThroughItsSteps() {
        assertEquals(ReadAloudPreferences.MIN_RATE, ReadAloudPreferences.clampRate(0.1f))
        assertEquals(ReadAloudPreferences.MAX_RATE, ReadAloudPreferences.clampRate(9f))
        assertEquals(ReadAloudPreferences.DEFAULT_RATE, ReadAloudPreferences.clampRate(Float.NaN))
        assertEquals(1.25f, ReadAloudPreferences.nextRate(1.0f))
        assertEquals(0.75f, ReadAloudPreferences.nextRate(2.0f))
        assertEquals(1.0f, ReadAloudPreferences.nextRate(0.8f))
    }
}
