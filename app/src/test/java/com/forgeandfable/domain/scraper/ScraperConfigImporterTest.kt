package com.forgeandfable.domain.scraper

import com.forgeandfable.domain.model.ScraperSourceType
import com.forgeandfable.domain.model.ScraperStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScraperConfigImporterTest {

    @Test
    fun buildConfigCreatesActivePastedJsonConfig() {
        val result = ScraperConfigImporter.buildConfig(validConfig())

        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config
        assertEquals("Fantasy Source", config.name)
        assertEquals("1.2.3", config.version)
        assertEquals("Useful fantasy catalog", config.description)
        assertEquals(ScraperSourceType.PASTED_JSON, config.sourceType)
        assertEquals(ScraperStatus.ACTIVE, config.status)
        assertTrue(config.isActive)
    }

    @Test
    fun buildConfigRejectsBlankInput() {
        val result = ScraperConfigImporter.buildConfig("   ")

        assertTrue(result is ScraperConfigImporter.ImportResult.Invalid)
    }

    @Test
    fun buildConfigRejectsUrlInputForThisPass() {
        val result = ScraperConfigImporter.buildConfig("https://example.com/scraper.json")

        assertTrue(result is ScraperConfigImporter.ImportResult.Invalid)
        assertEquals(
            "URL imports are not supported yet. Paste the raw JSON config for now.",
            (result as ScraperConfigImporter.ImportResult.Invalid).reason,
        )
    }

    private fun validConfig(): String =
        """
        {
          "name":"Fantasy Source",
          "version":"1.2.3",
          "description":"Useful fantasy catalog",
          "baseUrl":"https://example.com",
          "endpoints":{
            "search":{
              "method":"GET",
              "path":"/search",
              "responseMapping":{
                "itemsPath":"$.results",
                "titlePath":"$.title",
                "authorPath":"$.author",
                "idPath":"$.id"
              }
            }
          }
        }
        """.trimIndent()
}
