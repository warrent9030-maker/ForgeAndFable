package com.forgeandfable.domain.export

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/** Stable, punctuation-safe serialization for persisted and WorkManager export failures. */
internal object KindleFailureLogCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(failures: List<KindleExportStatus.BookFailure>): String =
        buildJsonArray {
            failures.forEach { failure ->
                add(
                    buildJsonObject {
                        put("bookId", failure.bookId)
                        put("title", failure.title)
                        put("reason", failure.reason)
                    },
                )
            }
        }.toString()

    fun decode(encoded: String?): List<KindleExportStatus.BookFailure> {
        if (encoded.isNullOrBlank() || encoded == "[]") return emptyList()

        return runCatching {
            json.parseToJsonElement(encoded).jsonArray.mapNotNull { element ->
                val value = element.jsonObject
                val bookId = value["bookId"]?.jsonPrimitive?.longOrNull ?: return@mapNotNull null
                val title = value["title"]?.jsonPrimitive?.content ?: return@mapNotNull null
                val reason = value["reason"]?.jsonPrimitive?.content ?: return@mapNotNull null
                KindleExportStatus.BookFailure(bookId, title, reason)
            }
        }.getOrElse {
            // Read existing rows written by releases before JSON serialization.
            decodeLegacy(encoded)
        }
    }

    private fun decodeLegacy(encoded: String): List<KindleExportStatus.BookFailure> {
        val recordSeparator = if ('\u001E' in encoded) "\u001E" else ","
        val fieldSeparator = if ('\u001F' in encoded) "\u001F" else "|"
        return encoded.split(recordSeparator).mapNotNull { segment ->
            val parts = segment.split(fieldSeparator, limit = 3)
            if (parts.size != 3) return@mapNotNull null
            KindleExportStatus.BookFailure(
                bookId = parts[0].toLongOrNull() ?: return@mapNotNull null,
                title = parts[1],
                reason = parts[2],
            )
        }
    }
}
