package com.forgeandfable.ui.screens.settings

import com.forgeandfable.domain.epub.ReaderFontFamily
import com.forgeandfable.domain.epub.ReaderFontSize
import org.junit.Assert.assertEquals
import org.junit.Test

class ReadingSummaryTest {
    @Test
    fun formatsEachFontFamilyWithItsFontSize() {
        assertEquals(
            "Inter · 16sp",
            readingSummary(SettingsUiState(fontFamily = ReaderFontFamily.INTER, fontSize = 16)),
        )
        assertEquals(
            "Literata · 28sp",
            readingSummary(SettingsUiState(fontFamily = ReaderFontFamily.LITERATA, fontSize = 28)),
        )
        assertEquals(
            "System · 12sp",
            readingSummary(SettingsUiState(fontFamily = ReaderFontFamily.SYSTEM, fontSize = 12)),
        )
    }

    @Test
    fun formatsEveryFamilyAcrossTheFullFontSizeRange() {
        ReaderFontFamily.entries.forEach { family ->
            (ReaderFontSize.MIN..ReaderFontSize.MAX).forEach { size ->
                assertEquals(
                    "${family.label} · ${size}sp",
                    readingSummary(SettingsUiState(fontFamily = family, fontSize = size)),
                )
            }
        }
    }
}
