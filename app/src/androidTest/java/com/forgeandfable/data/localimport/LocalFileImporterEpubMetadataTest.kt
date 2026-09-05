package com.forgeandfable.data.localimport

import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeandfable.ForgeAndFableApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class LocalFileImporterEpubMetadataTest {
    @Test
    fun importReadsDublinCoreTitleAndCreator() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<ForgeAndFableApp>()
        val imports = File(context.filesDir, "imports")
        val fixture = File(imports, "qa-metadata-fixture-${System.nanoTime()}.epub")
        var copiedPaths = emptyList<String>()
        try {
            imports.mkdirs()
            ZipOutputStream(fixture.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write("<container><rootfiles><rootfile full-path=\"OEBPS/content.opf\"/></rootfiles></container>".toByteArray())
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zip.write("<package xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><metadata><dc:title>Forge QA Reader Test</dc:title><dc:creator>Forge QA</dc:creator></metadata></package>".toByteArray())
                zip.closeEntry()
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", fixture)
            val imported = context.localFileImporter.importFiles(listOf(uri)).items.single()
            copiedPaths = imported.copiedPaths
            assertEquals("Forge QA Reader Test", imported.title)
            assertEquals("Forge QA", imported.author)
        } finally {
            copiedPaths.forEach { File(it).delete() }
            fixture.delete()
        }
    }
}
