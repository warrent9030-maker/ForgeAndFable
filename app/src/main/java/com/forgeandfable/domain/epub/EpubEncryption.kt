package com.forgeandfable.domain.epub

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * One font the container obfuscates, with the key that reverses it.
 * [key] is null when the book's unique identifier cannot produce one, in which
 * case the obfuscated file is dropped and the book renders in the system font.
 */
internal class ObfuscatedFont(
    /** Zip path of the font, relative to the container root. */
    val path: String,
    val algorithm: FontObfuscation,
    val key: ByteArray?,
)

/** The two font-obfuscation algorithms published for EPUB. Both only XOR the head of the file. */
internal enum class FontObfuscation(
    val uri: String,
    /** Bytes of the identifier digest used as the XOR key. */
    val keyLength: Int,
    /** Bytes of the font file the key is applied to. */
    val xorLength: Int,
) {
    IDPF("http://www.idpf.org/2008/embedding", keyLength = 20, xorLength = 1040),
    ADOBE("http://ns.adobe.com/pdf/enc#RC", keyLength = 16, xorLength = 1024);

    companion object {
        fun forUri(algorithm: String): FontObfuscation? =
            entries.firstOrNull { it.uri.equals(algorithm.trim(), ignoreCase = true) }
    }
}

/** What `META-INF/encryption.xml` says about a book. */
internal sealed interface EpubProtection {
    /** No encryption metadata at all. */
    data object None : EpubProtection

    /** Fonts are obfuscated; the text and images are readable as they are. */
    data class ObfuscatedFonts(val fonts: List<ObfuscatedFont>) : EpubProtection

    /** Content is protected by DRM. [message] is shown to the reader. */
    data class Protected(val message: String) : EpubProtection
}

/**
 * Reads the container's encryption metadata instead of trusting its presence.
 *
 * Font obfuscation — IDPF and Adobe — is what nearly every DRM-free EPUB with
 * embedded fonts declares here, so that file is not by itself evidence of DRM.
 * Only an entry that protects something other than a font, or an algorithm that
 * is neither of the two published font algorithms, is treated as DRM.
 */
internal object EpubEncryption {
    const val ENCRYPTION_PATH = "META-INF/encryption.xml"

    fun inspect(
        document: Document,
        /** Zip paths of the container's font files. */
        fontPaths: Set<String>,
        /** The package document's unique identifier, as written. */
        identifier: String?,
    ): EpubProtection {
        val encrypted = document.allElements("EncryptedData")
        if (encrypted.isEmpty()) return EpubProtection.None
        val fonts = encrypted.map { data ->
            val algorithm = data.firstChild("EncryptionMethod")?.getAttribute("Algorithm").orEmpty()
            val uri = data.firstChild("CipherData")
                ?.firstChild("CipherReference")
                ?.getAttribute("URI")
                .orEmpty()
            // CipherReference URIs are relative to the container root; a few
            // writers spell them relative to META-INF, which the resolver
            // normalises away.
            val path = resolveEpubPath("", uri)
            val obfuscation = FontObfuscation.forUri(algorithm)
            if (path.isBlank() || obfuscation == null || path !in fontPaths) {
                return EpubProtection.Protected(protectedMessage(algorithm))
            }
            ObfuscatedFont(path, obfuscation, identifier?.let { keyFor(it, obfuscation) })
        }
        return EpubProtection.ObfuscatedFonts(fonts)
    }

    /**
     * Reverses [font]'s obfuscation in [file], in place. Returns false — leaving
     * the file untouched — when the key cannot be derived or the result is not a
     * font, so the caller can drop the file and let the book fall back to the
     * system font stack.
     */
    fun deobfuscate(file: File, font: ObfuscatedFont): Boolean = runCatching {
        val key = font.key ?: return false
        val bytes = file.readBytes()
        for (index in 0 until minOf(font.algorithm.xorLength, bytes.size)) {
            bytes[index] = (bytes[index].toInt() xor key[index % key.size].toInt()).toByte()
        }
        if (!hasFontSignature(bytes)) return false
        file.writeBytes(bytes)
        true
    }.getOrDefault(false)

    /**
     * IDPF uses the SHA-1 of the identifier with its whitespace removed; Adobe
     * uses the publication's UUID as 16 raw bytes.
     */
    private fun keyFor(identifier: String, algorithm: FontObfuscation): ByteArray? = when (algorithm) {
        FontObfuscation.IDPF -> MessageDigest.getInstance("SHA-1")
            .digest(identifier.filterNot { it.isWhitespace() }.toByteArray(Charsets.UTF_8))
        FontObfuscation.ADOBE -> uuidBytes(identifier)
    }

    private fun uuidBytes(identifier: String): ByteArray? {
        val hex = identifier
            .replace("urn:uuid:", "", ignoreCase = true)
            .filterNot { it == '-' || it.isWhitespace() }
        if (hex.length != ADOBE_KEY_LENGTH * 2) return null
        return ByteArray(ADOBE_KEY_LENGTH) { index ->
            hex.substring(index * 2, index * 2 + 2).toIntOrNull(16)?.toByte() ?: return null
        }
    }

    /** A font file starts with a known sfnt or WOFF tag. Anything else is a wrong key. */
    private fun hasFontSignature(bytes: ByteArray): Boolean {
        if (bytes.size < 4) return false
        if (bytes[0].toInt() == 0 && bytes[1].toInt() == 1 && bytes[2].toInt() == 0 && bytes[3].toInt() == 0) {
            return true
        }
        val tag = String(bytes, 0, 4, Charsets.ISO_8859_1)
        return tag in FONT_TAGS
    }

    private fun protectedMessage(algorithm: String): String {
        val normalized = algorithm.trim().lowercase(Locale.US)
        return when {
            normalized.contains("lcp") || normalized == LCP_ALGORITHM ->
                "This EPUB is protected by Readium LCP DRM, which Forge & Fable can't open."
            normalized == ADEPT_ALGORITHM || normalized.contains("adept") ->
                "This EPUB is protected by Adobe DRM (ADEPT), which Forge & Fable can't open."
            normalized in FONT_ALGORITHMS ->
                "This EPUB encrypts more than its fonts, so it is DRM-protected and can't be opened here."
            normalized.isEmpty() ->
                "This EPUB's encryption metadata is incomplete, so it could not be opened safely."
            else ->
                "This EPUB is protected by DRM that Forge & Fable can't open."
        }
    }

    private fun Document.allElements(localName: String): List<Element> {
        val nodes = getElementsByTagName("*")
        return (0 until nodes.length)
            .mapNotNull { nodes.item(it) as? Element }
            .filter { element ->
                element.localName == localName || element.nodeName.substringAfter(':') == localName
            }
    }

    private fun Element.firstChild(localName: String): Element? {
        val children = childNodes
        return (0 until children.length)
            .mapNotNull { children.item(it) as? Element }
            .firstOrNull { it.localName == localName || it.nodeName.substringAfter(':') == localName }
    }

    private val FONT_TAGS = setOf("OTTO", "ttcf", "true", "typ1", "wOFF", "wOF2")
    private val FONT_ALGORITHMS = FontObfuscation.entries.map { it.uri.lowercase(Locale.US) }.toSet()
    private const val ADOBE_KEY_LENGTH = 16
    private const val LCP_ALGORITHM = "http://www.w3.org/2009/xmlenc11#aes256-gcm"
    private const val ADEPT_ALGORITHM = "http://www.w3.org/2001/04/xmlenc#aes128-cbc"
}
