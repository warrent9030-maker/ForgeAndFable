package com.forgeandfable.ui.screens.reader

import com.forgeandfable.domain.model.MediaFormat
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderFormatSupportTest {

    @Test
    fun unsupportedFormatGetsAnActionableMessage() {
        val message = unsupportedReaderFormatMessage(MediaFormat.UNKNOWN)

        assertTrue(message.contains("UNKNOWN"))
        // AZW3 now opens, so it is offered as an alternative rather than refused.
        assertTrue(message.contains("EPUB, AZW3, MOBI or PDF"))
    }
}
