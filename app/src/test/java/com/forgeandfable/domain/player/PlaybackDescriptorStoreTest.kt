package com.forgeandfable.domain.player

import android.content.SharedPreferences
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackDescriptorStoreTest {
    @Test fun `old descriptor without identity decodes safely`() {
        val decoded = PlaybackDescriptorCodec.decode("""{"libraryItemId":7,"urls":["/tmp/book.m4b"],"title":"Book","positionMs":12}""")
        assertNotNull(decoded)
        assertNull(decoded!!.refreshIdentity)
    }

    @Test fun `actual store persistence strips all remote URLs and signed secrets`() {
        val preferences = InMemorySharedPreferences()
        val store = PlaybackDescriptorStore(preferences.instance)
        store.write(
            PlaybackDescriptor(
                libraryItemId = 8,
                urls = listOf(
                    "https://cdn.test/path/token-secret/book.m4b?X-Amz-Signature=query-secret",
                    "http://cdn.test/other.m4b?token=other-secret",
                ),
                coverUrl = "https://images.test/path/signed-cover-secret.jpg?token=cover-query-secret",
                refreshIdentity = PlaybackRefreshIdentity("REAL_DEBRID", "durable-8", listOf("file-8")),
            ),
        )

        val persisted = preferences.values.values.single() as String
        assertFalse(persisted.contains("http://"))
        assertFalse(persisted.contains("https://"))
        assertFalse(persisted.contains("token-secret"))
        assertFalse(persisted.contains("query-secret"))
        assertFalse(persisted.contains("signed-cover-secret"))
        assertEquals("durable-8", store.read()!!.refreshIdentity!!.itemId)
    }

    @Test fun `actual store preserves old local descriptor restoration`() {
        val preferences = InMemorySharedPreferences()
        preferences.values["current"] = """{"libraryItemId":9,"urls":["content://books/local.m4b"],"positionMs":123}"""
        val restored = PlaybackDescriptorStore(preferences.instance).read()!!

        assertEquals(listOf("content://books/local.m4b"), restored.urls)
        assertNull(restored.refreshIdentity)
        assertEquals(123L, restored.positionMs)
    }

    @Test fun `remote restore uses durable identity and malformed identity clears`() {
        val valid = PlaybackDescriptor(
            libraryItemId = 10,
            urls = listOf("https://stale.test/signed.m4b?token=secret"),
            refreshIdentity = PlaybackRefreshIdentity("REAL_DEBRID", "durable-10", listOf("file-10")),
        )
        val refresh = PlaybackDescriptorRestorationPlan.decide(valid) as PlaybackDescriptorRestorationPlan.Decision.RefreshRemote
        assertEquals("durable-10", refresh.descriptor.itemId)

        val malformed = valid.copy(refreshIdentity = PlaybackRefreshIdentity("UNKNOWN", "durable-10"))
        assertEquals(PlaybackDescriptorRestorationPlan.Decision.Clear, PlaybackDescriptorRestorationPlan.decide(malformed))
    }

    @Test fun `legacy local restore remains local and legacy remote descriptor clears`() {
        val local = PlaybackDescriptor(libraryItemId = 11, urls = listOf("content://books/local.m4b"))
        val localDecision = PlaybackDescriptorRestorationPlan.decide(local) as PlaybackDescriptorRestorationPlan.Decision.RestoreLocal
        assertEquals(local.urls, localDecision.urls)

        val legacyRemote = PlaybackDescriptor(libraryItemId = 12, urls = listOf("https://stale.test/book.m4b"))
        assertEquals(PlaybackDescriptorRestorationPlan.Decision.Clear, PlaybackDescriptorRestorationPlan.decide(legacyRemote))
    }

    @Test fun `malformed and unknown remote identities are invalid`() {
        assertNull(PlaybackRefreshIdentity("FUTURE_PROVIDER", "book").toDescriptor())
        assertNull(PlaybackRefreshIdentity("REAL_DEBRID", "   ").toDescriptor())
        assertNull(PlaybackRefreshIdentity("TORBOX", "book", torBoxSourceType = "FUTURE_TYPE").toDescriptor())
    }

    private class InMemorySharedPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args!![0]] as? String ?: args[1]
                "contains" -> values.containsKey(args!![0])
                "getAll" -> values.toMap()
                "edit" -> editor()
                "registerOnSharedPreferenceChangeListener", "unregisterOnSharedPreferenceChangeListener" -> Unit
                else -> defaultValue(method.returnType)
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val pending = linkedMapOf<String, Any?>()
            val removals = linkedSetOf<String>()
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString" -> editor.also { pending[args!![0] as String] = args[1] }
                    "remove" -> editor.also { removals += args!![0] as String }
                    "clear" -> editor.also { removals += values.keys }
                    "commit" -> true.also { applyChanges(pending, removals) }
                    "apply" -> Unit.also { applyChanges(pending, removals) }
                    else -> editor
                }
            } as SharedPreferences.Editor
            return editor
        }

        private fun applyChanges(pending: Map<String, Any?>, removals: Set<String>) {
            removals.forEach(values::remove)
            values.putAll(pending)
        }

        private fun defaultValue(type: Class<*>): Any? = when (type) {
            java.lang.Boolean.TYPE -> false
            java.lang.Integer.TYPE -> 0
            java.lang.Long.TYPE -> 0L
            java.lang.Float.TYPE -> 0f
            else -> null
        }
    }
}
