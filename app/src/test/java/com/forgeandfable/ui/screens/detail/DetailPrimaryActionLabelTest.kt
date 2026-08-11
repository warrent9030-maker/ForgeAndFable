package com.forgeandfable.ui.screens.detail

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailPrimaryActionLabelTest {

    private fun playAction() = DetailPrimaryActionState(
        label = "Play",
        icon = Icons.Filled.PlayArrow,
        contentDescription = "Play audiobook",
        enabled = true,
        resumable = true,
    )

    private fun downloadAction() = DetailPrimaryActionState(
        label = "Download",
        icon = Icons.Filled.Download,
        contentDescription = "Download",
        enabled = true,
    )

    @Test
    fun `part-way through a book reads as Resume with the percentage`() {
        val label = DetailPrimaryActionLabel.compose(
            state = playAction(),
            readingProgress = 0.38f,
            isCompleted = false,
        )
        assertEquals("Resume · 38%", label)
    }

    @Test
    fun `an unopened book keeps the plain action`() {
        assertEquals(
            "Play",
            DetailPrimaryActionLabel.compose(playAction(), readingProgress = null, isCompleted = false),
        )
        assertEquals(
            "Play",
            DetailPrimaryActionLabel.compose(playAction(), readingProgress = 0f, isCompleted = false),
        )
    }

    @Test
    fun `a finished book is not offered as a resume`() {
        assertEquals(
            "Play",
            DetailPrimaryActionLabel.compose(playAction(), readingProgress = 1f, isCompleted = true),
        )
    }

    @Test
    fun `progress that truncates to the ends is not quoted`() {
        // 0% and 100% are noise, not positions: they'd read as a broken resume.
        // Truncation means only a genuinely-finished book reaches 100.
        assertEquals(
            "Play",
            DetailPrimaryActionLabel.compose(playAction(), readingProgress = 0.004f, isCompleted = false),
        )
        assertEquals(
            "Play",
            DetailPrimaryActionLabel.compose(playAction(), readingProgress = 1f, isCompleted = false),
        )
        // Almost-done is still a real position.
        assertEquals(
            "Resume · 99%",
            DetailPrimaryActionLabel.compose(playAction(), readingProgress = 0.999f, isCompleted = false),
        )
    }

    @Test
    fun `non-resumable actions keep their own wording`() {
        assertEquals(
            "Download",
            DetailPrimaryActionLabel.compose(downloadAction(), readingProgress = 0.38f, isCompleted = false),
        )
    }
}
