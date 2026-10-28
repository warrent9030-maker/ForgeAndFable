package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpNextPolicyTest {
    private val book1 = book(1, "The Way of Kings", "Stormlight Archive", 1.0)
    private val novella = book(2, "Edgedancer", "Stormlight Archive", 2.5)
    private val book2 = book(3, "Words of Radiance", "Stormlight Archive", 2.0)
    private val book3 = book(4, "Oathbringer", "Stormlight Archive", 3.0)
    private val other = book(5, "Mistborn", "Mistborn", 1.0)

    @Test
    fun explicitPickWinsOverTheSeries() {
        val next = UpNextPolicy.nextBook(book1, listOf(book1, book2, other), explicitPickId = other.id, continueSeries = true)

        assertEquals(other, next)
    }

    @Test
    fun explicitPickAppliesEvenWithTheSeriesRuleOff() {
        assertEquals(other, UpNextPolicy.nextBook(book1, listOf(other), other.id, continueSeries = false))
    }

    @Test
    fun explicitPickOfTheCurrentBookIsIgnored() {
        assertEquals(book2, UpNextPolicy.nextBook(book1, listOf(book1, book2), book1.id, continueSeries = true))
    }

    @Test
    fun seriesOrderHonoursFractionalNumbers() {
        val library = listOf(book3, novella, book1, book2)

        assertEquals(book2, UpNextPolicy.nextBook(book1, library, null, true))
        assertEquals(novella, UpNextPolicy.nextBook(book2, library, null, true))
        assertEquals(book3, UpNextPolicy.nextBook(novella, library, null, true))
        assertNull(UpNextPolicy.nextBook(book3, library, null, true))
    }

    @Test
    fun gapsInTheNumberingAreSkippedOver() {
        val book7 = book(9, "Book Seven", "Stormlight Archive", 7.0)

        assertEquals(book7, UpNextPolicy.nextBook(book3, listOf(book1, book3, book7), null, true))
    }

    @Test
    fun finishedBooksAreSkipped() {
        val library = listOf(book1, book2.copy(isFinished = true), novella)

        assertEquals(novella, UpNextPolicy.nextBook(book1, library, null, true))
    }

    @Test
    fun noSeriesOrNoNumberMeansNothingFollows() {
        val loose = book(6, "Standalone", "", null)
        val unnumbered = book(7, "Side Story", "Stormlight Archive", null)

        assertNull(UpNextPolicy.nextBook(loose, listOf(loose, book1, book2), null, true))
        assertNull(UpNextPolicy.nextBook(unnumbered, listOf(unnumbered, book1, book2), null, true))
    }

    @Test
    fun otherMediaTypesAreIgnored() {
        val ebook = book(8, "Words of Radiance (ebook)", "Stormlight Archive", 2.0, MediaType.EBOOK)

        assertEquals(book3, UpNextPolicy.nextBook(book1, listOf(ebook, book3), null, true))
        assertNull(UpNextPolicy.nextBook(book1, listOf(ebook), explicitPickId = ebook.id, continueSeries = true))
    }

    @Test
    fun seriesNamesMatchIgnoringCaseAndSpacing() {
        val messy = book2.copy(seriesName = "  stormlight   ARCHIVE ")

        assertEquals(messy, UpNextPolicy.nextBook(book1, listOf(messy), null, true))
    }

    @Test
    fun seriesRuleOffMeansNothingWithoutAPick() {
        assertNull(UpNextPolicy.nextBook(book1, listOf(book2), null, continueSeries = false))
    }

    @Test
    fun aSleepTimerThatCalledTimeSuppressesContinuation() {
        assertTrue(UpNextPolicy.suppressedBySleepTimer(PlaybackState(sleepTimerIsEndOfChapter = true)))
        assertTrue(UpNextPolicy.suppressedBySleepTimer(PlaybackState(sleepTimerIsFading = true)))
        assertTrue(UpNextPolicy.suppressedBySleepTimer(PlaybackState(sleepTimerRemainingMs = 0L)))
    }

    @Test
    fun noTimerOrATimerWithTimeLeftDoesNotSuppress() {
        assertFalse(UpNextPolicy.suppressedBySleepTimer(PlaybackState()))
        assertFalse(UpNextPolicy.suppressedBySleepTimer(PlaybackState(sleepTimerRemainingMs = 120_000L)))
    }

    private fun book(
        id: Long,
        title: String,
        series: String,
        number: Double?,
        mediaType: MediaType = MediaType.AUDIOBOOK,
    ) = LibraryItemEntity(
        id = id,
        title = title,
        author = "Brandon Sanderson",
        mediaType = mediaType,
        format = if (mediaType == MediaType.AUDIOBOOK) MediaFormat.M4B else MediaFormat.EPUB,
        source = ContentSource.LOCAL,
        sourceId = "local:$id",
        seriesName = series,
        seriesNumber = number,
    )
}
