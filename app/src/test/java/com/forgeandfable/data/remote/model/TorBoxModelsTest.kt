package com.forgeandfable.data.remote.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TorBoxModelsTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun downloadResponseDecodesObjectData() {
        val response = json.decodeFromString<TorBoxDownloadResponse>(
            """
            {
              "success": true,
              "data": {
                "url": "https://example.com/download.m4b",
                "torrent_id": 123
              }
            }
            """.trimIndent(),
        )

        assertTrue(response.success)
        assertEquals("https://example.com/download.m4b", response.data?.url)
        assertEquals(123, response.data?.torrentId)
    }

    @Test
    fun downloadResponseDecodesStringDataAsUrl() {
        val response = json.decodeFromString<TorBoxDownloadResponse>(
            """
            {
              "success": true,
              "detail": "Download requested successfully.",
              "data": "https://nexus-096.neur.tb-cdn.example/file.m4b"
            }
            """.trimIndent(),
        )

        assertTrue(response.success)
        assertEquals("Download requested successfully.", response.detail)
        assertEquals("https://nexus-096.neur.tb-cdn.example/file.m4b", response.data?.url)
    }

    @Test
    fun createTorrentResponseDecodesDocumentedDataShape() {
        val response = json.decodeFromString<TorBoxCreateTorrentResponse>(
            """
            {
              "success": true,
              "error": null,
              "detail": "Torrent Added Successfully",
              "data": {
                "hash": "abc123",
                "torrent_id": 456,
                "auth_id": "user-1"
              }
            }
            """.trimIndent(),
        )

        assertTrue(response.success)
        assertEquals("Torrent Added Successfully", response.detail)
        assertEquals(456, response.data?.resolvedTorrentId)
        assertEquals("abc123", response.data?.hash)
    }

    @Test
    fun createTorrentResponseDecodesPrimitiveDataAsTorrentId() {
        val response = json.decodeFromString<TorBoxCreateTorrentResponse>(
            """{"success":true,"data":789}""",
        )

        assertTrue(response.success)
        assertEquals(789, response.data?.resolvedTorrentId)
    }

    @Test
    fun createTorrentResponseDecodesTopLevelTorrentId() {
        val response = json.decodeFromString<TorBoxCreateTorrentResponse>(
            """{"success":true,"torrent_id":321}""",
        )

        assertTrue(response.success)
        assertEquals(321, response.data?.resolvedTorrentId)
    }

    @Test
    fun createResponseDecodesUsenetAndWebDownloadIds() {
        val usenetResponse = json.decodeFromString<TorBoxCreateTorrentResponse>(
            """{"success":true,"data":{"usenet_id":654}}""",
        )
        val webResponse = json.decodeFromString<TorBoxCreateTorrentResponse>(
            """{"success":true,"data":{"web_id":987}}""",
        )

        assertTrue(usenetResponse.success)
        assertEquals(654, usenetResponse.data?.resolvedItemId)
        assertTrue(webResponse.success)
        assertEquals(987, webResponse.data?.resolvedItemId)
    }

    @Test
    fun createWebDownloadResponseDecodesDocumentedDataShape() {
        val response = json.decodeFromString<TorBoxCreateTorrentResponse>(
            """
            {
              "success": true,
              "error": null,
              "data": {
                "hash": "demo-hash",
                "webdownload_id": 246,
                "auth_id": "demo-user",
                "jdownloader_id": null,
                "link_list": ["https://example.com/book.m4b"]
              }
            }
            """.trimIndent(),
        )

        assertTrue(response.success)
        assertEquals(246, response.data?.webDownloadId)
        assertEquals(246, response.data?.resolvedItemId)
        assertEquals("demo-hash", response.data?.hash)
    }

    @Test
    fun createWebDownloadResponseAcceptsTopLevelIdAndLegacyAliases() {
        for (key in listOf("webdownload_id", "web_id", "webdl_id", "id")) {
            for (payload in listOf("\"$key\":135", "\"data\":{\"$key\":135}")) {
                val response = json.decodeFromString<TorBoxCreateTorrentResponse>(
                    """{"success":true,$payload}""",
                )
                assertEquals("Failed to decode $payload", 135, response.data?.resolvedItemId)
            }
        }
    }
}
