package com.forgeandfable.ui.screens.sources

import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.domain.model.ScraperSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceImportPreviewTest {
    @Test
    fun exposesOnlyReviewMetadataWhileRetainingValidatedConfig() {
        val config = ScraperConfigEntity(
            name = "Audio Source",
            description = "Audiobook results",
            configJson = "{}",
            sourceType = ScraperSourceType.URL,
            sourceUrl = "https://example.com/source.json",
        )

        val preview = SourceImportPreview(config)

        assertEquals("Audio Source", preview.name)
        assertEquals("Audiobook results", preview.description)
        assertEquals("https://example.com/source.json", preview.sourceUrl)
        assertEquals(config, preview.config)
    }

    @Test
    fun pastedConfigHasNoRemoteUrlInPreview() {
        val preview = SourceImportPreview(
            ScraperConfigEntity(
                name = "Pasted Source",
                configJson = "{}",
                sourceType = ScraperSourceType.PASTED_JSON,
            ),
        )

        assertNull(preview.sourceUrl)
    }
}
