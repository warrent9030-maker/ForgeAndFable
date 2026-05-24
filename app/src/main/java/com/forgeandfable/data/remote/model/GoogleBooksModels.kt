package com.forgeandfable.data.remote.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GoogleBooksResponse(
    val items: List<GoogleBookItem>? = null,
)

@Serializable
data class GoogleBookItem(
    val id: String = "",
    @SerialName("volumeInfo")
    val volumeInfo: GoogleBookVolumeInfo = GoogleBookVolumeInfo(),
)

@Serializable
data class GoogleBookVolumeInfo(
    val title: String = "",
    val authors: List<String>? = null,
    val description: String? = null,
    @SerialName("pageCount")
    val pageCount: Int? = null,
    @SerialName("publishedDate")
    val publishedDate: String? = null,
    @SerialName("imageLinks")
    val imageLinks: GoogleBookImageLinks? = null,
    @SerialName("infoLink")
    val infoLink: String? = null,
    @SerialName("canonicalVolumeLink")
    val canonicalVolumeLink: String? = null,
    @SerialName("industryIdentifiers")
    val industryIdentifiers: List<GoogleBookIndustryIdentifier>? = null,
)

@Serializable
data class GoogleBookImageLinks(
    val thumbnail: String? = null,
    @SerialName("smallThumbnail")
    val smallThumbnail: String? = null,
)

@Serializable
data class GoogleBookIndustryIdentifier(
    val type: String? = null,
    val identifier: String? = null,
)
