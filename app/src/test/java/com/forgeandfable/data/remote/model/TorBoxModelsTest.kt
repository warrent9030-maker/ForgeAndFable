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
}
