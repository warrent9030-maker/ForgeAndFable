package com.forgeandfable.data.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class StorageFormattingTest {
    @Test
    fun formatFileSizeUsesReadableUnits() {
        assertEquals("0 B", StorageFormatting.formatFileSize(0))
        assertEquals("512 B", StorageFormatting.formatFileSize(512))
        assertEquals("1.0 KB", StorageFormatting.formatFileSize(1024))
        assertEquals("1.5 MB", StorageFormatting.formatFileSize(1_572_864))
        assertEquals("2.0 GB", StorageFormatting.formatFileSize(2_147_483_648))
    }
}
