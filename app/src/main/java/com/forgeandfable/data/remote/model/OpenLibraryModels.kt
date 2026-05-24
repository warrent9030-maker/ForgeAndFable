package com.forgeandfable.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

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

@Serializable
data class OpenLibraryDescription(
    val value: String? = null,
) {
    // When description is a plain string, kotlinx.serialization handles it
    // via the "value" field in the polymorphic case.
    // When it's an object: {"value": "..."}, we capture it here.
}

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
