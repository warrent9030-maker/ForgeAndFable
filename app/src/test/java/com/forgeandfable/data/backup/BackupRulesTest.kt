package com.forgeandfable.data.backup

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * Guards the automatic backup path where Android actually reads it: the two
 * rule files and the manifest.
 *
 * The defect this covers was invisible to every Kotlin test — the rule files
 * excluded the library while the manifest promised a backup. These assertions
 * fail if that comes back.
 */
class BackupRulesTest {

    @Test
    fun `every scope excludes the database and the credential stores`() {
        val required = listOf(
            "database" to "forge_and_fable.db",
            "sharedpref" to "forge_torbox_secure.xml",
            "sharedpref" to "forge_real_debrid_secure.xml",
            "sharedpref" to "forge_scraper_secure.xml",
            "sharedpref" to "forge_opds_secure.xml",
            // Queued catalogue downloads carry provider links, which can hold a key.
            "database" to "androidx.work.workdb",
            // Cover art re-fetches from its source; its bulk would overflow the
            // per-app backup quota and take the snapshot with it.
            "file" to "artwork/",
        )
        scopes().forEach { (name, excluded) ->
            required.forEach { entry ->
                assertTrue("$name no longer excludes $entry", entry in excluded)
            }
        }
    }

    /**
     * The snapshot directory is what makes `allowBackup="true"` honest. Nothing
     * may exclude it, or a device change arrives with an empty library again.
     */
    @Test
    fun `no scope excludes the snapshot directory`() {
        scopes().forEach { (name, excluded) ->
            val matches = excluded.filter { (domain, path) ->
                domain == "file" && path.trimEnd('/').substringAfterLast('/') == LibrarySnapshotFiles.DIRECTORY_NAME
            }
            assertEquals("$name excludes the snapshot directory: $matches", emptyList<Pair<String, String>>(), matches)
        }
    }

    /** A cloud restore and a phone-to-phone transfer must carry the same set. */
    @Test
    fun `the three scopes exclude exactly the same paths`() {
        val all = scopes().map { it.second }.distinct()
        assertEquals("rule files disagree: $all", 1, all.size)
    }

    @Test
    fun `manifest keeps backup on and names both rule files`() {
        val manifest = sourceFile("src/main/AndroidManifest.xml").readText()
        assertTrue(
            "allowBackup must stay true: the sanitized snapshot is what rides the backup",
            manifest.contains("android:allowBackup=\"true\""),
        )
        assertTrue(manifest.contains("android:fullBackupContent=\"@xml/backup_rules\""))
        assertTrue(manifest.contains("android:dataExtractionRules=\"@xml/data_extraction_rules\""))
    }

    private fun scopes(): List<Pair<String, List<Pair<String, String>>>> {
        val fullBackup = document("src/main/res/xml/backup_rules.xml")
        val extraction = document("src/main/res/xml/data_extraction_rules.xml")
        return listOf(
            "full backup" to exclusions(fullBackup.documentElement),
            "cloud backup" to exclusions(section(extraction.documentElement, "cloud-backup")),
            "device transfer" to exclusions(section(extraction.documentElement, "device-transfer")),
        )
    }

    private fun document(relative: String): Document =
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(sourceFile(relative))

    /** Gradle runs unit tests from the module directory; walk up if that changes. */
    private fun sourceFile(relative: String): File {
        var directory: File? = File(".").absoluteFile
        while (directory != null) {
            val candidate = File(directory, relative)
            if (candidate.isFile) return candidate
            directory = directory.parentFile
        }
        return File(relative)
    }

    private fun section(parent: Element, name: String): Element {
        val nodes = parent.getElementsByTagName(name)
        check(nodes.length == 1) { "expected exactly one <$name> section, found ${nodes.length}" }
        return nodes.item(0) as Element
    }

    private fun exclusions(parent: Element): List<Pair<String, String>> {
        val nodes = parent.getElementsByTagName("exclude")
        return (0 until nodes.length).map { index ->
            val element = nodes.item(index) as Element
            element.getAttribute("domain") to element.getAttribute("path")
        }
    }
}
