package com.forgeandfable.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// ─── Audnexus Book (GET /books/{asin}) ────────────────────────────

@Serializable
data class AudnexusBookResponse(
    val asin: String = "",
    val title: String = "",
    val subtitle: String? = null,
    val authors: List<AudnexusPerson>? = null,
    val narrators: List<AudnexusPerson>? = null,
    @SerialName("publisherName")
    val publisherName: String? = null,
    val summary: String? = null,
    val image: String? = null,
    @SerialName("releaseDate")
    val releaseDate: String? = null,
    @SerialName("runtimeLengthMin")
    val runtimeLengthMin: Int? = null,
    @SerialName("seriesPrimary")
    val seriesPrimary: AudnexusSeries? = null,
    @SerialName("seriesSecondary")
    val seriesSecondary: AudnexusSeries? = null,
    val genres: List<AudnexusGenre>? = null,
    val language: String? = null,
    @SerialName("formatType")
    val formatType: String? = null,
    val isbn: String? = null,
    val rating: String? = null,
    val region: String? = null,
)

@Serializable
data class AudnexusPerson(
    val name: String = "",
)

@Serializable
data class AudnexusSeries(
    val name: String = "",
    val position: String? = null,
)

@Serializable
data class AudnexusGenre(
    val name: String = "",
    val type: String? = null,
)

// ─── Audnexus Author Search (GET /authors?name=...) ───────────────

@Serializable
data class AudnexusAuthorSearchItem(
    val asin: String = "",
    val name: String = "",
)

@Serializable
data class AudnexusAuthorResponse(
    val asin: String = "",
    val name: String = "",
    val description: String? = null,
    val image: String? = null,
)

// ─── Audnexus Chapters (GET /books/{asin}/chapters) ──────────────

@Serializable
data class AudnexusChaptersResponse(
    val asin: String = "",
    @SerialName("brandIntroDurationMs")
    val brandIntroDurationMs: Long? = null,
    @SerialName("brandOutroDurationMs")
    val brandOutroDurationMs: Long? = null,
    val chapters: List<AudnexusChapter>? = null,
)

@Serializable
data class AudnexusChapter(
    @SerialName("lengthMs")
    val lengthMs: Long = 0,
    @SerialName("startOffsetMs")
    val startOffsetMs: Long = 0,
    @SerialName("startOffsetSec")
    val startOffsetSec: Int = 0,
    val title: String = "",
)

// ─── Audible Catalog Search (api.audible.{tld}/1.0/catalog/products) ──

@Serializable
data class AudibleCatalogResponse(
    val products: List<AudibleCatalogProduct>? = null,
)

@Serializable
data class AudibleCatalogProduct(
    val asin: String = "",
    val title: String? = null,
    val subtitle: String? = null,
    val authors: List<AudnexusPerson>? = null,
    val narrators: List<AudnexusPerson>? = null,
    @SerialName("publisher_name")
    val publisherName: String? = null,
    @SerialName("publisher_summary")
    val publisherSummary: String? = null,
    @SerialName("merchandising_summary")
    val merchandisingSummary: String? = null,
    @SerialName("product_images")
    val productImages: Map<String, String>? = null,
    @SerialName("release_date")
    val releaseDate: String? = null,
    @SerialName("publication_datetime")
    val publicationDatetime: String? = null,
    @SerialName("runtime_length_min")
    val runtimeLengthMin: Int? = null,
    val language: String? = null,
)

// ─── Unified result returned by the repository ────────────────────

data class AudibleSearchResult(
    val asin: String,
    val title: String,
    val subtitle: String? = null,
    val author: String? = null,
    val narrator: String? = null,
    val description: String? = null,
    val coverUrl: String? = null,
    val durationMin: Int? = null,
    val language: String? = null,
    val isbn: String? = null,
    val seriesName: String? = null,
    val seriesPosition: String? = null,
    val genres: List<String>? = null,
    val publisher: String? = null,
    val publishedYear: String? = null,
)
