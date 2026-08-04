package com.forgeandfable.data.remote

/**
 * Builds Audible public catalog product URLs for browse feeds.
 * Keywords are optional — omit them for clean BestSellers / AvgRating / date sorts.
 */
fun buildAudibleCatalogUrl(
    sortBy: String,
    limit: Int,
    region: String = "us",
    keywords: String? = null,
    responseGroups: String = "product_desc,contributors,product_attrs,product_extended_attrs,media",
): String {
    val tld = AUDIBLE_REGION_TLD[region] ?: ".com"
    val params = mutableMapOf(
        "num_results" to limit.coerceIn(1, 50).toString(),
        "products_sort_by" to sortBy,
        "response_groups" to responseGroups,
    )
    val trimmedKeywords = keywords?.trim().orEmpty()
    if (trimmedKeywords.isNotEmpty()) {
        params["keywords"] = trimmedKeywords
    }
    val queryString = params.entries.joinToString("&") {
        "${it.key}=${it.value.encodeAudibleUrl()}"
    }
    return "https://api.audible$tld/1.0/catalog/products?$queryString"
}

internal val AUDIBLE_REGION_TLD = mapOf(
    "us" to ".com",
    "ca" to ".ca",
    "uk" to ".co.uk",
    "au" to ".com.au",
    "fr" to ".fr",
    "de" to ".de",
    "jp" to ".co.jp",
    "it" to ".it",
    "in" to ".in",
    "es" to ".es",
)

private fun String.encodeAudibleUrl(): String =
    java.net.URLEncoder.encode(this, "UTF-8")
