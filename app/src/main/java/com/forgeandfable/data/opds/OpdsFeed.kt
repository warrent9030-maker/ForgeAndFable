package com.forgeandfable.data.opds

import com.forgeandfable.domain.model.MediaFormat

/** One page of an OPDS 1.2 (Atom) catalogue; every URL is absolute. */
data class OpdsFeed(
    val title: String,
    val entries: List<OpdsEntry>,
    /** The following page (rel="next"), if any. */
    val nextUrl: String? = null,
    val search: OpdsSearch? = null,
)

/**
 * A navigation entry leads to another feed ([navigationUrl]); a book has
 * acquisition links, of which [acquisitions] keeps the formats the app opens.
 */
data class OpdsEntry(
    val title: String,
    val authors: List<String> = emptyList(),
    val summary: String? = null,
    val navigationUrl: String? = null,
    val isBook: Boolean = false,
    val acquisitions: List<OpdsAcquisition> = emptyList(),
    val coverUrl: String? = null,
    val thumbnailUrl: String? = null,
) {
    val authorLine: String get() = authors.joinToString(", ")
}

data class OpdsAcquisition(
    val url: String,
    val mimeType: String,
    val format: MediaFormat,
    /** The link's own title, e.g. Gutenberg's "EPUB (no images)". */
    val label: String? = null,
)

/** Where a feed says it can be searched. */
sealed interface OpdsSearch {
    /** An Atom URL template with `{searchTerms}`. */
    data class Template(val template: String) : OpdsSearch

    /** An OpenSearch description document that holds the template. */
    data class Description(val url: String) : OpdsSearch
}
