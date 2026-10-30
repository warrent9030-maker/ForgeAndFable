package com.forgeandfable.domain.xml

import org.w3c.dom.Document
import org.xml.sax.InputSource
import java.io.StringReader
import java.nio.charset.StandardCharsets
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException

/**
 * Parses XML from files and servers the app doesn't control (EPUB packages,
 * OPDS feeds) without entity expansion, DTDs or any external access.
 */
object SafeXml {
    private val ENTITY_DECLARATION = Regex("""(?is)<!\s*ENTITY\b""")

    /** @throws IllegalArgumentException when [xmlText] declares entities. */
    fun parse(xmlText: String): Document {
        val text = xmlText.removePrefix("\uFEFF").trimStart()
        require(!ENTITY_DECLARATION.containsMatchIn(text)) { "XML contains unsafe entity declarations." }

        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isValidating = false
            isExpandEntityReferences = false
            runCatching { isXIncludeAware = false }
            setFeatureIfSupported(XMLConstants.FEATURE_SECURE_PROCESSING, true)
            setFeatureIfSupported(EXTERNAL_GENERAL_ENTITIES, false)
            setFeatureIfSupported(EXTERNAL_PARAMETER_ENTITIES, false)
            setFeatureIfSupported(LOAD_EXTERNAL_DTD, false)
            setAttributeIfSupported(ACCESS_EXTERNAL_DTD, "")
            setAttributeIfSupported(ACCESS_EXTERNAL_SCHEMA, "")
        }
        val builder = factory.newDocumentBuilder().apply {
            // The resolver is the hard boundary: even XML providers that ignore or
            // reject one of the optional feature flags cannot read files or network DTDs.
            setEntityResolver { _, _ -> InputSource(StringReader("")) }
        }
        return builder.parse(text.byteInputStream(StandardCharsets.UTF_8))
    }

    private fun DocumentBuilderFactory.setFeatureIfSupported(name: String, enabled: Boolean) {
        try {
            setFeature(name, enabled)
        } catch (_: ParserConfigurationException) {
            // Android XML providers differ. Entity declarations are pre-rejected and
            // the DocumentBuilder resolver still blocks all external access.
        } catch (_: AbstractMethodError) {
            // Older provider implementation; keep the provider-independent controls.
        }
    }

    private fun DocumentBuilderFactory.setAttributeIfSupported(name: String, value: String) {
        try {
            setAttribute(name, value)
        } catch (_: IllegalArgumentException) {
            // Not every Android XML provider implements the JAXP 1.5 access controls.
        }
    }

    private const val EXTERNAL_GENERAL_ENTITIES = "http://xml.org/sax/features/external-general-entities"
    private const val EXTERNAL_PARAMETER_ENTITIES = "http://xml.org/sax/features/external-parameter-entities"
    private const val LOAD_EXTERNAL_DTD = "http://apache.org/xml/features/nonvalidating/load-external-dtd"
    private const val ACCESS_EXTERNAL_DTD = "http://javax.xml.XMLConstants/property/accessExternalDTD"
    private const val ACCESS_EXTERNAL_SCHEMA = "http://javax.xml.XMLConstants/property/accessExternalSchema"
}
