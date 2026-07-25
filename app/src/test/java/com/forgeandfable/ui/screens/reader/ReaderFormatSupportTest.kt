package com.forgeandfable.ui.screens.reader

import com.forgeandfable.domain.model.MediaFormat
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderFormatSupportTest {


    @Test
    fun azw3ReturnsActionableUnsupportedMessage() {
        val message = unsupportedReaderFormatMessage(MediaFormat.AZW3)

        assertTrue(message.contains("AZW3"))
        assertTrue(message.contains("EPUB or PDF"))
    }
}
