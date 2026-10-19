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

    @Test
    fun buildConfigStoresSourceUrlForDownloadedJson() {
        val result = ScraperConfigImporter.buildConfig(
            validConfig(),
            sourceUrl = "https://example.com/provider.json",
        )

        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config
        assertEquals(ScraperSourceType.URL, config.sourceType)
        assertEquals("https://example.com/provider.json", config.sourceUrl)
    }

    @Test
    fun buildConfigAcceptsInkAndEchoAdapterSchema() {
        val result = ScraperConfigImporter.buildConfig(inkAndEchoConfig())

        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config
        assertEquals("Ink & Echo Usenet (Audiobooks)", config.name)
        assertEquals("1.0.0", config.version)
        assertTrue(config.configJson.contains("\"baseUrl\":\"https://usenet-proxy.16drewk.workers.dev\""))
        assertTrue(config.configJson.contains("\"path\":\"/audiobook/search\""))
        assertTrue(config.configJson.contains("\"mediaTypeValue\":\"audiobook\""))

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val mapping = (parsed as JsonScraperParser.ValidationResult.Valid).contract.endpoints.search.responseMapping
        assertEquals("$.sizeBytes", mapping.fileSizePath)
        assertEquals("$.posted", mapping.postedDatePath)
        assertEquals("$.seeders", mapping.seedersPath)
        assertEquals("$.debridCache", mapping.debridCachePath)
    }

    @Test
    fun buildConfigAcceptsInkAndEchoDocsSearchSchema() {
        val result = ScraperConfigImporter.buildConfig(inkAndEchoDocsSearchConfig())

        if (result is ScraperConfigImporter.ImportResult.Invalid) {
            org.junit.Assert.fail(result.reason)
        }
        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config
        assertEquals("Public Audio Example", config.name)

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val contract = (parsed as JsonScraperParser.ValidationResult.Valid).contract
        assertEquals("https://api.example.com", contract.baseUrl)
        assertEquals("/public-audio?q={query}", contract.endpoints.search.path)
        assertEquals("$.coverUrl", contract.endpoints.search.responseMapping.coverUrlPath)
        assertEquals("audiobook", contract.endpoints.search.responseMapping.mediaTypeValue)
    }

    @Test
    fun buildConfigAcceptsKnabenRootRequestResponseSchema() {
        val result = ScraperConfigImporter.buildConfig(knabenConfig())

        if (result is ScraperConfigImporter.ImportResult.Invalid) {
            org.junit.Assert.fail(result.reason)
        }
        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config
        assertEquals("Knaben", config.name)

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val contract = (parsed as JsonScraperParser.ValidationResult.Valid).contract
        assertEquals("https://api.knaben.org", contract.baseUrl)
        assertEquals("/v1", contract.endpoints.search.path)
        assertEquals("$.hits", contract.endpoints.search.responseMapping.itemsPath)
        assertEquals("$.magnetUrl", contract.endpoints.search.responseMapping.idPath)
        assertEquals("$.magnetUrl", contract.endpoints.search.responseMapping.mediaUrlPath)
        assertEquals("audiobook", contract.endpoints.search.responseMapping.mediaTypeValue)
    }

    @Test
    fun buildConfigMapsDownloadUrlToMediaUrlPath() {
        val result = ScraperConfigImporter.buildConfig(downloadUrlConfig())

        if (result is ScraperConfigImporter.ImportResult.Invalid) {
            org.junit.Assert.fail(result.reason)
        }
        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val contract = (parsed as JsonScraperParser.ValidationResult.Valid).contract
        assertEquals("$.downloadUrl", contract.endpoints.search.responseMapping.idPath)
        assertEquals("$.downloadUrl", contract.endpoints.search.responseMapping.mediaUrlPath)
    }

    @Test
    fun buildConfigKeepsFixedPostQueryStringForForgeFableBestSearch() {
        val result = ScraperConfigImporter.buildConfig(forgeFableBestSearchConfig())

        if (result is ScraperConfigImporter.ImportResult.Invalid) {
            org.junit.Assert.fail(result.reason)
        }
        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val contract = (parsed as JsonScraperParser.ValidationResult.Valid).contract
        assertEquals("https://inkandecho-builder.pages.dev", contract.baseUrl)
        assertEquals(
            "/audiobook/search?debrid=torbox&torboxTier=standard&profile=best&client=ie_b4f4e8b8f4752a657d6e17cc&cacheBust=power-search-v1-refresh-1",
            contract.endpoints.search.path,
        )
        assertEquals("POST", contract.endpoints.search.method.name)
        assertEquals(
            """{"title":"{TITLE}","author":"{AUTHOR}","limit":500,"contentType":"audiobook"}""",
            contract.endpoints.search.body,
        )
        assertEquals("$.infoHash", contract.endpoints.search.responseMapping.idPath)
        assertEquals("$.infoHash", contract.endpoints.search.responseMapping.mediaUrlPath)
    }

    @Test
    fun buildConfigNormalizesAdapterTitleTemplateInUrl() {
        val result = ScraperConfigImporter.buildConfig(adapterTitleTemplateUrlConfig())

        if (result is ScraperConfigImporter.ImportResult.Invalid) {
            org.junit.Assert.fail(result.reason)
        }
        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val contract = (parsed as JsonScraperParser.ValidationResult.Valid).contract
        assertEquals("/search?title={TITLE}&author={AUTHOR}&type=audiobook", contract.endpoints.search.path)
    }

    @Test
    fun buildConfigMapsAdapterOffsetPagination() {
        val result = ScraperConfigImporter.buildConfig(adapterOffsetPaginationConfig())

        if (result is ScraperConfigImporter.ImportResult.Invalid) {
            org.junit.Assert.fail(result.reason)
        }
        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val pagination = (parsed as JsonScraperParser.ValidationResult.Valid)
            .contract
            .endpoints
            .search
            .pagination!!
        assertEquals(PaginationStrategy.OFFSET, pagination.strategy)
        assertEquals("from", pagination.paramName)
        assertEquals(25, pagination.pageSize)
        assertEquals(3, pagination.maxPages)
        assertEquals(250, pagination.maxTotalItems)
        assertEquals(0L, pagination.interRequestDelayMs)
    }

    @Test
    fun buildConfigMapsAdapterCursorPaginationAndPrefixesCursorPath() {
        val result = ScraperConfigImporter.buildConfig(adapterCursorPaginationConfig())

        if (result is ScraperConfigImporter.ImportResult.Invalid) {
            org.junit.Assert.fail(result.reason)
        }
        assertTrue(result is ScraperConfigImporter.ImportResult.Valid)
        val config = (result as ScraperConfigImporter.ImportResult.Valid).config

        val parsed = JsonScraperParser.validate(config.configJson)
        assertTrue(parsed is JsonScraperParser.ValidationResult.Valid)
        val pagination = (parsed as JsonScraperParser.ValidationResult.Valid)
            .contract
            .endpoints
            .search
            .pagination!!
        assertEquals(PaginationStrategy.CURSOR, pagination.strategy)
        assertEquals("cursor", pagination.paramName)
        assertEquals("$.paging.next", pagination.cursorPath)
    }

    @Test
    fun buildConfigRejectsAdapterAuthorizationHeader() {
        val result = ScraperConfigImporter.buildConfig(unsafeHeaderAdapterConfig())

        assertTrue(result is ScraperConfigImporter.ImportResult.Invalid)
        assertTrue((result as ScraperConfigImporter.ImportResult.Invalid).reason.contains("Authorization"))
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

    private fun inkAndEchoConfig(): String =
        """
        {
          "schemaVersion": "1.0.0",
          "id": "inkandecho-usenet-audiobooks",
          "name": "Ink & Echo Usenet (Audiobooks)",
          "version": "1.0.0",
          "description": "Exclusive TorBox Pro Usenet search for Audiobooks.",
          "provides": ["source"],
          "contentType": "audiobook",
          "adapters": {
            "source": {
              "cacheNotifyUrl": "https://usenet-proxy.16drewk.workers.dev/audiobook/debrid-notify",
              "request": {
                "method": "POST",
                "url": "https://usenet-proxy.16drewk.workers.dev/audiobook/search",
                "timeout": 30000,
                "headers": {
                  "Accept": "application/json",
                  "Content-Type": "application/json"
                },
                "body": {
                  "title": "{TITLE}",
                  "author": "{AUTHOR}",
                  "limit": 500
                }
              },
              "response": {
                "type": "json",
                "resultsPath": "results",
                "mapping": {
                  "title": "title",
                  "author": "author",
                  "url": "url",
                  "sizeBytes": "sizeBytes",
                  "seeders": "seeders",
                  "format": "format",
                  "date": "posted",
                  "debridCache": "debridCache"
                }
              }
            }
          }
        }
        """.trimIndent()

    private fun inkAndEchoDocsSearchConfig(): String =
        """
        {
          "kind": "search",
          "id": "public-audio-example",
          "name": "Public Audio Example",
          "description": "Fictional public-domain audio API.",
          "trustLabel": "Public Catalog",
          "lawfulNote": "Only returns public-domain media from this fictional API.",
          "capabilities": {
            "search": true,
            "acquire": true
          },
          "search": {
            "request": {
              "method": "GET",
              "url": "https://api.example.com/public-audio?q={QUERY}",
              "headers": {
                "Accept": "application/json"
              },
              "timeout": 15000
            },
            "response": {
              "type": "json",
              "resultsPath": "items",
              "mapping": {
                "title": "title",
                "author": "author",
                "audioUrl": "audio.downloadUrl",
                "cover": "coverUrl",
                "fileType": "audio.format",
                "runtimeMinutes": "durationMinutes"
              }
            }
          }
        }
        """.trimIndent()

    private fun knabenConfig(): String =
        """
        {
          "id": "knaben",
          "name": "Knaben",
          "version": "1.0.0",
          "type": "torrent",
          "description": "Knaben audiobook search",
          "request": {
            "method": "POST",
            "url": "https://api.knaben.org/v1",
            "headers": {
              "Content-Type": "application/json"
            },
            "body": {
              "query": "{TITLE}",
              "search_field": "title",
              "size": 50,
              "categories": [1003000]
            }
          },
          "response": {
            "type": "json",
            "resultsPath": "hits",
            "mapping": {
              "title": "title",
              "magnetUrl": "magnetUrl",
              "size": "bytes",
              "seeders": "seeders"
            }
          },
          "matching": {
            "field": "title",
            "threshold": 0.6,
            "algorithm": "fuzzy"
          }
        }
        """.trimIndent()

    private fun downloadUrlConfig(): String =
        """
        {
          "kind": "search",
          "id": "download-url-source",
          "name": "Download URL Source",
          "contentType": "audiobook",
          "search": {
            "request": {
              "method": "GET",
              "url": "https://downloads.example.com/search?q={QUERY}"
            },
            "response": {
              "type": "json",
              "resultsPath": "items",
              "mapping": {
                "title": "title",
                "author": "author",
                "downloadUrl": "downloadUrl",
                "fileType": "format"
              }
            }
          }
        }
        """.trimIndent()

    private fun forgeFableBestSearchConfig(): String =
        """
        {
          "schemaVersion": "1.0.0",
          "kind": "search",
          "id": "forgefable-v1-bestsearch-torbox-audiobook",
          "name": "Forge & Fable Best Search - Audiobooks (TorBox)",
          "version": "1.0.0",
          "description": "Audiobooks source forged in the fires of Forge & Fable.",
          "contentType": "audiobook",
          "debrid": "torbox",
          "search": {
            "request": {
              "method": "POST",
              "url": "https://inkandecho-builder.pages.dev/audiobook/search?debrid=torbox&torboxTier=standard&profile=best&client=ie_b4f4e8b8f4752a657d6e17cc&cacheBust=power-search-v1-refresh-1",
              "timeout": 30000,
              "headers": {
                "Accept": "application/json",
                "Content-Type": "application/json"
              },
              "body": {
                "title": "{TITLE}",
                "author": "{AUTHOR}",
                "limit": 500,
                "contentType": "audiobook"
              }
            },
            "response": {
              "type": "json",
              "resultsPath": "results",
              "mapping": {
                "title": "title",
                "author": "author",
                "sizeBytes": "sizeBytes",
                "seeders": "seeders",
                "format": "format",
                "date": "posted",
                "debridCache": "debridCache",
                "tags": "tags",
                "qualityScore": "qualityScore",
                "qualityTier": "qualityTier",
                "sourceLabel": "sourceLabel",
                "mediaType": "mediaType",
                "supportedServices": "supportedServices",
                "resolverLabel": "resolverLabel",
                "serviceLabel": "serviceLabel",
                "compatibilityLabel": "compatibilityLabel",
                "requiresTorBoxPro": "requiresTorBoxPro",
                "usenetOnly": "usenetOnly",
                "url": "url",
                "magnetUrl": "magnetUrl",
                "infoHash": "infoHash"
              }
            }
          }
        }
        """.trimIndent()

    private fun adapterTitleTemplateUrlConfig(): String =
        """
        {
          "kind": "search",
          "id": "title-template-source",
          "name": "Title Template Source",
          "contentType": "audiobook",
          "search": {
            "request": {
              "method": "GET",
              "url": "https://api.example.com/search?title={TITLE}&author={AUTHOR}&type=audiobook",
              "headers": {
                "Accept": "application/json"
              }
            },
            "response": {
              "type": "json",
              "resultsPath": "items",
              "mapping": {
                "title": "title",
                "author": "author",
                "downloadUrl": "downloadUrl"
              }
            }
          }
        }
        """.trimIndent()

    private fun adapterOffsetPaginationConfig(): String =
        """
        {
          "kind": "search",
          "id": "offset-source",
          "name": "Offset Source",
          "contentType": "ebook",
          "search": {
            "request": {
              "method": "GET",
              "url": "https://api.example.com/search?q={QUERY}"
            },
            "response": {
              "type": "json",
              "resultsPath": "items",
              "mapping": {
                "title": "title",
                "author": "author",
                "downloadUrl": "downloadUrl"
              }
            },
            "pagination": {
              "type": "offset",
              "offsetParam": "from",
              "pageSize": 25,
              "maxPages": 3,
              "maxTotalItems": 250,
              "delayMs": 0
            }
          }
        }
        """.trimIndent()

    private fun adapterCursorPaginationConfig(): String =
        """
        {
          "kind": "search",
          "id": "cursor-source",
          "name": "Cursor Source",
          "contentType": "ebook",
          "search": {
            "request": {
              "method": "GET",
              "url": "https://api.example.com/search?q={QUERY}"
            },
            "response": {
              "type": "json",
              "resultsPath": "items",
              "mapping": {
                "title": "title",
                "author": "author",
                "downloadUrl": "downloadUrl"
              }
            },
            "pagination": {
              "type": "cursor",
              "cursorParam": "cursor",
              "cursorPath": "paging.next"
            }
          }
        }
        """.trimIndent()

    private fun unsafeHeaderAdapterConfig(): String =
        """
        {
          "kind": "search",
          "id": "unsafe-header-source",
          "name": "Unsafe Header Source",
          "contentType": "audiobook",
          "search": {
            "request": {
              "method": "GET",
              "url": "https://api.example.com/search?q={QUERY}",
              "headers": {
                "Authorization": "Bearer embedded-token"
              }
            },
            "response": {
              "type": "json",
              "resultsPath": "items",
              "mapping": {
                "title": "title",
                "author": "author",
                "downloadUrl": "downloadUrl"
              }
            }
          }
        }
        """.trimIndent()
}
