package com.forgeandfable.data.localimport

import java.io.File
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipFile
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class EpubFileMetadata(
    val title: String? = null,
    val author: String? = null,
)

/** Reads the package Dublin Core fields, while leaving filename fallback to the importer. */
object EpubMetadataReader {
    fun read(file: File): EpubFileMetadata = runCatching {
        ZipFile(file).use { zip ->
            val container = zip.getEntry("META-INF/container.xml") ?: return@use EpubFileMetadata()
            val containerDoc = zip.getInputStream(container).use(::parseXml)
            val opfPath = elements(containerDoc, "rootfile").firstOrNull()
                ?.getAttribute("full-path")?.takeIf { it.isNotBlank() }
                ?: return@use EpubFileMetadata()
            val opf = zip.getEntry(opfPath) ?: return@use EpubFileMetadata()
            val doc = zip.getInputStream(opf).use(::parseXml)
            val metadata = elements(doc, "metadata").firstOrNull()
            EpubFileMetadata(
                title = metadata?.let { children(it, "title") }
                    ?.firstNotNullOfOrNull { it.textContent.trim().takeIf { value -> value.isNotBlank() } },
                author = metadata?.let { children(it, "creator") }
                    ?.firstNotNullOfOrNull { it.textContent.trim().takeIf { value -> value.isNotBlank() } },
            )
        }
    }.getOrDefault(EpubFileMetadata())

    private fun parseXml(input: InputStream) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        isExpandEntityReferences = false
        setFeatureIfSupported(XMLConstants.FEATURE_SECURE_PROCESSING, true)
        setFeatureIfSupported("http://xml.org/sax/features/external-general-entities", false)
        setFeatureIfSupported("http://xml.org/sax/features/external-parameter-entities", false)
        setFeatureIfSupported("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
    }.newDocumentBuilder().apply {
        setEntityResolver { _, _ -> org.xml.sax.InputSource(java.io.StringReader("")) }
    }.parse(ByteArrayInputStream(input.readBytesLimited(MAX_XML_BYTES)))

    private fun InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val read = read(buffer)
            if (read < 0) return output.toByteArray()
            total += read
            require(total <= limit) { "EPUB metadata exceeds the allowed size" }
            output.write(buffer, 0, read)
        }
    }

    private fun DocumentBuilderFactory.setFeatureIfSupported(name: String, enabled: Boolean) {
        runCatching { setFeature(name, enabled) }
    }

    private fun elements(document: org.w3c.dom.Document, name: String) =
        (0 until document.getElementsByTagName("*").length)
            .map { document.getElementsByTagName("*").item(it) }
            .filterIsInstance<org.w3c.dom.Element>()
            .filter { it.localName == name || it.nodeName.substringAfter(':') == name }

    private fun children(parent: org.w3c.dom.Element, name: String) =
        (0 until parent.getElementsByTagName("*").length)
            .map { parent.getElementsByTagName("*").item(it) }
            .filterIsInstance<org.w3c.dom.Element>()
            .filter { element ->
                (element.localName == name || element.nodeName.substringAfter(':') == name) &&
                    element.namespaceURI == DC_NAMESPACE
            }

    private const val DC_NAMESPACE = "http://purl.org/dc/elements/1.1/"
    private const val MAX_XML_BYTES = 2 * 1024 * 1024
}
