package com.forgeandfable.data.opds

import android.content.SharedPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.net.UnknownServiceException

class OpdsCatalogueStoreTest {
    @Test
    fun `saved catalogues survive a new store on the same file`() = runBlocking {
        val backing = InMemorySharedPreferences()
        val saved = OpdsCatalogueStore { backing.instance }
            .save(title = "Library", url = "https://books.example.com/opds", username = "reader", password = "s3cret")

        val reopened = OpdsCatalogueStore { backing.instance }

        assertEquals(listOf(saved), reopened.observe().first())
        assertEquals("s3cret", reopened.get(saved.id)?.password)
    }

    @Test
    fun `saving the same address again updates it in place`() = runBlocking {
        val store = OpdsCatalogueStore { InMemorySharedPreferences().instance }
        val first = store.save("Library", "https://books.example.com/opds", "reader", "old")

        val second = store.save("Library", "https://books.example.com/opds", "reader", "new")

        assertEquals(first.id, second.id)
        assertEquals(listOf("new"), store.observe().first().map { it.password })
    }

    @Test
    fun `a password without a username is not kept`() = runBlocking {
        val store = OpdsCatalogueStore { InMemorySharedPreferences().instance }

        val saved = store.save("Library", "https://books.example.com/opds", "", "orphan")

        assertNull(saved.username)
        assertNull(saved.password)
        assertFalse(saved.hasCredentials)
    }

    @Test
    fun `removing a catalogue forgets its sign-in`() = runBlocking {
        val backing = InMemorySharedPreferences()
        val store = OpdsCatalogueStore { backing.instance }
        val saved = store.save("Library", "https://books.example.com/opds", "reader", "s3cret")

        store.remove(saved.id)

        assertTrue(store.observe().first().isEmpty())
        assertFalse(backing.values.values.joinToString().contains("s3cret"))
    }

    @Test
    fun `download errors name the problem, never the link`() {
        val link = "https://kavita.example.com/api/opds/KEY123/download/1"
        val messages = listOf(
            OpdsDownloadWorker.downloadError(IllegalStateException("Download failed for $link: HTTP 401 Unauthorized")),
            OpdsDownloadWorker.downloadError(IllegalStateException("Download failed for $link: HTTP 404 Not Found")),
            OpdsDownloadWorker.downloadError(IllegalStateException("Download failed for $link: HTTP 503 Busy")),
            OpdsDownloadWorker.downloadError(UnknownServiceException("CLEARTEXT communication to $link not permitted")),
            OpdsDownloadWorker.downloadError(IOException("timeout $link")),
        )

        assertEquals(
            listOf(
                OpdsError.AUTH_FAILED.message,
                "The catalogue no longer has this file.",
                OpdsError.SERVER.message,
                OpdsError.HTTPS_REQUIRED.message,
                OpdsError.UNREACHABLE.message,
            ),
            messages,
        )
    }

    @Test
    fun `the catalogue store and queued download links stay out of android backups`() {
        listOf("src/main/res/xml/backup_rules.xml", "src/main/res/xml/data_extraction_rules.xml").forEach { path ->
            val rules = File(path).readText()
            val sections = Regex("""<(full-backup-content|cloud-backup|device-transfer)>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL)
                .findAll(rules).map { it.groupValues[2] }.toList()
            assertTrue(path, sections.isNotEmpty())
            sections.forEach { section ->
                assertTrue(path, section.contains("""<exclude domain="sharedpref" path="forge_opds_secure.xml" />"""))
                assertTrue(path, section.contains("""<exclude domain="database" path="androidx.work.workdb" />"""))
            }
        }
    }

    /** lens ux-2026-11-01-6: an http:// catalogue keeps saying so after the one-time warning. */
    @Test
    fun `plain http catalogues are marked, https ones aren't`() {
        assertTrue(OpdsCatalogue("1", "Home", "http://192.168.1.20:8080/opds").isPlainHttp)
        assertTrue(OpdsCatalogue("2", "Home", "HTTP://nas.local/opds").isPlainHttp)
        assertFalse(OpdsCatalogue("3", "Library", "https://books.example.com/opds").isPlainHttp)
    }

    /** Just enough SharedPreferences for the store: strings, commit. */
    private class InMemorySharedPreferences {
        val values = linkedMapOf<String, Any?>()
        val instance: SharedPreferences = Proxy.newProxyInstance(
            SharedPreferences::class.java.classLoader,
            arrayOf(SharedPreferences::class.java),
        ) { _, method, args ->
            when (method.name) {
                "getString" -> values[args!![0]] as? String ?: args[1]
                "edit" -> editor()
                else -> null
            }
        } as SharedPreferences

        private fun editor(): SharedPreferences.Editor {
            val pending = linkedMapOf<String, Any?>()
            lateinit var editor: SharedPreferences.Editor
            editor = Proxy.newProxyInstance(
                SharedPreferences.Editor::class.java.classLoader,
                arrayOf(SharedPreferences.Editor::class.java),
            ) { _, method, args ->
                when (method.name) {
                    "putString" -> editor.also { pending[args!![0] as String] = args[1] }
                    "commit" -> true.also { values.putAll(pending) }
                    "apply" -> Unit.also { values.putAll(pending) }
                    else -> editor
                }
            } as SharedPreferences.Editor
            return editor
        }
    }
}
