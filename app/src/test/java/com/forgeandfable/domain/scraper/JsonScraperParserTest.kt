package com.forgeandfable.domain.scraper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JsonScraperParserTest {

    @Test
    fun validateAcceptsValidConfig() {
        val result = JsonScraperParser.validate(validConfig())

        assertTrue(result is JsonScraperParser.ValidationResult.Valid)
        val contract = (result as JsonScraperParser.ValidationResult.Valid).contract
        assertEquals("Fantasy Source", contract.name)
        assertEquals("1.2.3", contract.version)
    }

    @Test
    fun validateRejectsMalformedJson() {
        val result = JsonScraperParser.validate("{ nope")

        assertTrue(result is JsonScraperParser.ValidationResult.Invalid)
    }

    @Test
    fun validateRejectsMissingBaseUrl() {
        val result = JsonScraperParser.validate(
            validConfig().replace("\"baseUrl\":\"https://example.com\",", ""),
        )

        assertTrue(result is JsonScraperParser.ValidationResult.Invalid)
    }

    @Test
    fun validateRejectsMissingSearchPath() {
        val result = JsonScraperParser.validate(
            validConfig().replace("\"path\":\"/search\",", "\"path\":\"\","),
        )

        assertTrue(result is JsonScraperParser.ValidationResult.Invalid)
        assertEquals(
            "search.path is required",
            (result as JsonScraperParser.ValidationResult.Invalid).reason,
        )
    }

    @Test
    fun validateRejectsInsecureBaseUrl() {
        val result = JsonScraperParser.validate(
            validConfig().replace("\"baseUrl\":\"https://example.com\"", "\"baseUrl\":\"http://example.com\""),
        )

        assertTrue(result is JsonScraperParser.ValidationResult.Invalid)
        assertTrue((result as JsonScraperParser.ValidationResult.Invalid).reason.contains("HTTPS"))
    }

    @Test
    fun validateRejectsUnsafeHeaders() {
        val result = JsonScraperParser.validate(
            validConfig().replace(
                "\"path\":\"/search\",",
                """
                "path":"/search",
                "headers":{"Authorization":"Bearer embedded-token"},
                """.trimIndent(),
            ),
        )

        assertTrue(result is JsonScraperParser.ValidationResult.Invalid)
        assertTrue((result as JsonScraperParser.ValidationResult.Invalid).reason.contains("Authorization"))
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
              "params":{"q":"{query}"},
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
