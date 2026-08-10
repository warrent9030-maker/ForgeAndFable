package com.forgeandfable.domain.player

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebridCacheHintsTest {
    @Test
    fun parsesBooleanTrue() {
        val hints = DebridCacheHints.fromJsonElement(JsonPrimitive(true))
        assertTrue(hints.torBox == true)
        assertTrue(hints.realDebrid == true)
        assertEquals(listOf("TorBox cached", "Real-Debrid cached"), hints.labels())
    }

    @Test
    fun parsesBooleanFalse() {
        val hints = DebridCacheHints.fromJsonElement(JsonPrimitive(false))
        assertEquals(false, hints.torBox)
        assertEquals(false, hints.realDebrid)
        assertEquals(listOf("Not cached"), hints.labels())
    }

    @Test
    fun parsesProviderObject() {
        val element = buildJsonObject {
            put("torbox", JsonPrimitive(false))
            put("realdebrid", JsonPrimitive(true))
        }
        val hints = DebridCacheHints.fromJsonElement(element)
        assertEquals(false, hints.torBox)
        assertEquals(true, hints.realDebrid)
        assertEquals(listOf("Real-Debrid cached"), hints.labels())
    }

    @Test
    fun labelsBothProvidersWhenCached() {
        val element = buildJsonObject {
            put("torbox", JsonPrimitive(true))
            put("real-debrid", JsonPrimitive(true))
        }
        assertEquals(
            listOf("TorBox cached", "Real-Debrid cached"),
            DebridCacheHints.fromJsonElement(element).labels(),
        )
    }

    @Test
    fun readsLabelsBackFromDescription() {
        val hints = DebridCacheHints.fromDescription("M4B • TorBox cached • 1.2 GB")
        assertEquals(true, hints.torBox)
        assertEquals(null, hints.realDebrid)
        assertTrue(hints.isCachedOnEnabledProvider(torBoxEnabled = true, realDebridEnabled = false))
        assertFalse(hints.isCachedOnEnabledProvider(torBoxEnabled = false, realDebridEnabled = true))
    }

    @Test
    fun preferredProviderPrefersRealDebridWhenBothEnabledAndCached() {
        val hints = DebridCacheHints(torBox = true, realDebrid = true)
        assertEquals(
            DebridCacheProvider.REAL_DEBRID,
            hints.preferredProvider(torBoxEnabled = true, realDebridEnabled = true),
        )
    }

    @Test
    fun preferredProviderUsesTorBoxWhenOnlyTorBoxCached() {
        val hints = DebridCacheHints(torBox = true, realDebrid = false)
        assertEquals(
            DebridCacheProvider.TORBOX,
            hints.preferredProvider(torBoxEnabled = true, realDebridEnabled = true),
        )
    }

    @Test
    fun ignoresUnknownJsonShapes() {
        val raw = Json.parseToJsonElement("""{"unexpected":[]}""")
        assertEquals(DebridCacheHints(), DebridCacheHints.fromJsonElement(raw))
    }
}
