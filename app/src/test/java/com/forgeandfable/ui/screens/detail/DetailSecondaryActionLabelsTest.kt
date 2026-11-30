package com.forgeandfable.ui.screens.detail

import com.forgeandfable.data.storage.StorageFormatting
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailSecondaryActionLabelsTest {
    private val bytes = 85_700_000L
    private val size = StorageFormatting.formatFileSize(bytes)

    @Test
    fun removeDownloadSaysWhatAndHowMuchToTalkBack() {
        assertEquals("Remove download, $size", DetailSecondaryActionLabels.removeDownloadDescription(bytes, isRemoving = false))
        assertTrue(DetailSecondaryActionLabels.removeDownload(bytes, isRemoving = false).endsWith(size))
    }

    @Test
    fun playNextToggleIsSpokenAsTheActionItTakes() {
        assertEquals("Play next", DetailSecondaryActionLabels.playNextDescription(isPick = false))
        assertEquals("Remove from Play next", DetailSecondaryActionLabels.playNextDescription(isPick = true))
    }
}
