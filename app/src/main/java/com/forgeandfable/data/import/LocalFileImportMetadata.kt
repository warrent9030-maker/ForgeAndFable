package com.forgeandfable.data.localimport

import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import java.util.Locale

object LocalFileImportMetadata {
    /**
     * What the import pickers offer. Android files .mobi and .azw3 under
     * Kindle MIME types, so without them those books could not be picked.
     */
    val PICKER_MIME_TYPES = arrayOf(
        "application/epub+zip",
        "application/pdf",
        "application/x-mobipocket-ebook",
        "application/vnd.amazon.ebook",
        "application/vnd.amazon.mobi8-ebook",
        "application/x-mobi8-ebook",
        "audio/*",
        "application/octet-stream",
    )

    private val extensionFormats = mapOf(
        "epub" to MediaFormat.EPUB,
        "pdf" to MediaFormat.PDF,
        "mobi" to MediaFormat.MOBI,
        "azw3" to MediaFormat.AZW3,
        "mp3" to MediaFormat.MP3,
        "m4b" to MediaFormat.M4B,
        "m4a" to MediaFormat.M4A,
        "aac" to MediaFormat.AAC,
        "ogg" to MediaFormat.OGG,
        "flac" to MediaFormat.FLAC,
    )

    private val audioFormats = setOf(
        MediaFormat.MP3,
        MediaFormat.M4B,
        MediaFormat.M4A,
        MediaFormat.AAC,
        MediaFormat.OGG,
        MediaFormat.FLAC,
    )

    fun inferFormat(displayName: String, mimeType: String?): MediaFormat? {
        val extension = displayName.substringAfterLast('.', missingDelimiterValue = "")
            .lowercase(Locale.US)
        extensionFormats[extension]?.let { return it }
        return when {
            mimeType == "application/epub+zip" -> MediaFormat.EPUB
            mimeType == "application/pdf" -> MediaFormat.PDF
            mimeType == "application/x-mobipocket-ebook" || mimeType == "application/mobi" -> MediaFormat.MOBI
            mimeType == "application/vnd.amazon.ebook" ||
                mimeType == "application/vnd.amazon.mobi8-ebook" ||
                mimeType == "application/x-mobi8-ebook" -> MediaFormat.AZW3
            mimeType == "audio/mpeg" || mimeType == "audio/mp3" -> MediaFormat.MP3
            mimeType == "audio/mp4" || mimeType == "audio/x-m4a" -> MediaFormat.M4A
            mimeType == "audio/aac" -> MediaFormat.AAC
            mimeType == "audio/ogg" -> MediaFormat.OGG
            mimeType == "audio/flac" || mimeType == "audio/x-flac" -> MediaFormat.FLAC
            else -> null
        }
    }

    fun mediaTypeFor(format: MediaFormat): MediaType =
        if (format in audioFormats) MediaType.AUDIOBOOK else MediaType.EBOOK

    fun parseTitleAndAuthor(displayName: String): Pair<String, String> {
        val stem = displayName.substringBeforeLast('.')
            .replace('_', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
            .ifBlank { displayName }
        val cleaned = withoutPartSuffix(stem)

        Regex("""(?i)^(.+?)\s+by\s+(.+)$""").matchEntire(cleaned)?.let { match ->
            return match.groupValues[1].trim() to match.groupValues[2].trim()
        }

        val dashParts = cleaned.split(Regex("""\s+-\s+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (dashParts.size >= 2) {
            val first = dashParts.first()
            val rest = dashParts.drop(1).joinToString(" - ")
            return if (looksLikeAuthor(first) && !looksLikeAuthor(rest)) {
                rest to first
            } else {
                first to rest
            }
        }

        return cleaned to "Unknown Author"
    }

    fun groupKeyForAudio(displayName: String): String? {
        val base = withoutPartSuffix(displayName.substringBeforeLast('.'))
            .lowercase(Locale.US)
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
        return base.replace(" ", "").takeIf { it.length >= 4 }
    }

    fun sourceIdForHash(hash: String): String = "LOCAL_FILE:$hash"

    fun sourceIdForHashes(hashes: List<String>): String =
        sourceIdForHash(hashes.sorted().joinToString("+"))

    fun safeFileName(name: String): String =
        name.replace(Regex("""[^\w.\- ]+"""), "_")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', '_')
            .ifBlank { "imported-file" }

    private fun withoutPartSuffix(value: String): String {
        var result = value.trim()
        val patterns = listOf(
            Regex("""(?i)\s*[-_. ]+(?:part|pt|disc|disk|cd|chapter|ch)\s*\d{1,4}(?:\s+of\s+\d{1,4})?\s*$"""),
            Regex("""(?i)\s*[-_. ]+\d{1,4}\s+of\s+\d{1,4}\s*$"""),
            Regex("""\s*[-_. ]+\d{1,4}\s*$"""),
        )
        patterns.forEach { pattern ->
            result = result.replace(pattern, "").trim()
        }
        return result.ifBlank { value.trim() }
    }

    private fun looksLikeAuthor(value: String): Boolean {
        val words = value.split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (words.firstOrNull()?.lowercase(Locale.US) in setOf("a", "an", "the")) return false
        if (value.contains(Regex("""\b[A-Z]\."""))) return true
        if (words.size in 2..4 && words.all { it.firstOrNull()?.isUpperCase() == true }) return true
        return value.contains(",")
    }
}
