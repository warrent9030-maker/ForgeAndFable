package com.forgeandfable.data.remote.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// ─── OpenLibrary Search (search.json) ──────────────────────────

@Serializable
data class OpenLibrarySearchResponse(
    @SerialName("numFound")
    val numFound: Int = 0,
    val docs: List<OpenLibraryDoc>? = null,
)

@Serializable
data class OpenLibraryDoc(
    val title: String = "",
    @SerialName("author_name")
    val authorName: List<String>? = null,
    @SerialName("first_publish_year")
    val firstPublishYear: Int? = null,
    @SerialName("cover_edition_key")
    val coverEditionKey: String? = null,
    @SerialName("edition_key")
    val editionKey: List<String>? = null,
    @SerialName("cover_i")
    val coverI: Long? = null,
    val key: String = "",
    val isbn: List<String>? = null,
    val language: List<String>? = null,
    val publisher: List<String>? = null,
    val subject: List<String>? = null,
    @SerialName("subject_key")
    val subjectKey: List<String>? = null,
    val ia: List<String>? = null,
    @SerialName("has_fulltext")
    val hasFullText: Boolean? = null,
    @SerialName("public_scan_b")
    val publicScan: Boolean? = null,
    @SerialName("lending_identifier_s")
    val lendingIdentifier: String? = null,
    @SerialName("edition_count")
    val editionCount: Int? = null,
    @SerialName("ebook_count_i")
    val ebookCount: Int? = null,
)

// ─── OpenLibrary Works (/{key}.json) ───────────────────────────

@Serializable
data class OpenLibraryWorksResponse(
    val description: OpenLibraryDescription? = null,
    val covers: List<Long>? = null,
    @SerialName("first_publish_date")
    val firstPublishDate: String? = null,
)

@Serializable(with = OpenLibraryDescriptionSerializer::class)
data class OpenLibraryDescription(
    val value: String? = null,
)

/**
 * Handles polymorphic OpenLibrary descriptions which can be either a
 * plain JSON string or a JSON object: {"type": "/type/text", "value": "..."}
 */
object OpenLibraryDescriptionSerializer : KSerializer<OpenLibraryDescription> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("OpenLibraryDescription", PrimitiveKind.STRING)

    override fun deserialize(decoder: Decoder): OpenLibraryDescription {
        val input = decoder as? JsonDecoder
            ?: throw IllegalStateException("Expected JsonDecoder")
        return when (val element = input.decodeJsonElement()) {
            is JsonPrimitive -> OpenLibraryDescription(value = element.content)
            is JsonObject -> {
                val value = element["value"] as? JsonPrimitive
                OpenLibraryDescription(value = value?.content)
            }
            else -> OpenLibraryDescription(value = null)
        }
    }

    override fun serialize(encoder: Encoder, value: OpenLibraryDescription) {
        encoder.encodeString(value.value ?: "")
    }
}

// ─── OpenLibrary Subjects (/subjects/{subject}.json) ───────────

@Serializable
data class OpenLibrarySubjectResponse(
    val name: String = "",
    @SerialName("work_count")
    val workCount: Int = 0,
    val works: List<OpenLibrarySubjectWork>? = null,
)

@Serializable
data class OpenLibrarySubjectWork(
    val key: String = "",
    val title: String = "",
    val authors: List<OpenLibrarySubjectAuthor>? = null,
    @SerialName("first_publish_year")
    val firstPublishYear: Int? = null,
    @SerialName("cover_id")
    val coverId: Long? = null,
    @SerialName("cover_edition_key")
    val coverEditionKey: String? = null,
    @SerialName("edition_count")
    val editionCount: Int? = null,
    @SerialName("ebook_count_i")
    val ebookCount: Int? = null,
    val subject: List<String>? = null,
    @SerialName("ia")
    val internetArchiveIds: List<String>? = null,
    @SerialName("has_fulltext")
    val hasFullText: Boolean? = null,
    @SerialName("public_scan_b")
    val publicScan: Boolean? = null,
)

@Serializable
data class OpenLibrarySubjectAuthor(
    val name: String = "",
)

// ─── Unified search result ─────────────────────────────────────

data class OpenLibrarySearchResult(
    val title: String,
    val author: String? = null,
    val publishedYear: String? = null,
    val coverUrl: String? = null,
    val editionKey: String? = null,
    val workKey: String? = null,
    val isbn: String? = null,
    val description: String? = null,
    val publisher: String? = null,
    val languages: List<String> = emptyList(),
    val subjects: List<String> = emptyList(),
    val internetArchiveIds: List<String> = emptyList(),
    val hasFullText: Boolean = false,
    val publicScan: Boolean = false,
    val lendingIdentifier: String? = null,
    val editionCount: Int = 0,
    val ebookCount: Int = 0,
)
