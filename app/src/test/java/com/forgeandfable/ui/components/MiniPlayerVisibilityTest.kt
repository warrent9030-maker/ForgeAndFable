package com.forgeandfable.ui.components

import androidx.compose.ui.layout.ContentScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniPlayerVisibilityTest {
    @Test
    fun `shows while playing or when media is loaded`() {
        assertTrue(MiniPlayerVisibility.shouldShow(isPlaying = true, durationMs = 0L))
        assertTrue(MiniPlayerVisibility.shouldShow(isPlaying = false, durationMs = 1_000L))
    }

    @Test
    fun `shows when a titled session remains after pause without duration`() {
        assertTrue(
            MiniPlayerVisibility.shouldShow(
                isPlaying = false,
                durationMs = 0L,
                hasTitle = true,
            ),
        )
    }

    @Test
    fun `hides after stop clears playback duration and title`() {
        assertFalse(MiniPlayerVisibility.shouldShow(isPlaying = false, durationMs = 0L))
        assertFalse(
            MiniPlayerVisibility.shouldShow(
                isPlaying = false,
                durationMs = 0L,
                hasTitle = false,
            ),
        )
    }
}

class CoverContentScaleTest {
    @Test
    fun `fits full cover art instead of cropping edges`() {
        // Non-2:3 Audible/ebook art must remain fully visible in fixed frames.
        assertSame(ContentScale.Fit, CoverContentScale)
    }
}

class CoverMonogramTest {
    @Test
    fun `builds initials from multi-word titles`() {
        assertEquals("PH", coverMonogram("Project Hail Mary"))
        assertEquals("HP", coverMonogram("Cover of Harry Potter"))
    }

    @Test
    fun `falls back for blank labels`() {
        assertEquals("?", coverMonogram("   "))
        assertEquals("A", coverMonogram("Alone"))
    }

    @Test
    fun `does not crash on symbol-only titles`() {
        assertEquals("?", coverMonogram("!!!"))
        assertEquals("?", coverMonogram("…"))
        assertEquals("?", coverMonogram("① ②"))
    }
}
