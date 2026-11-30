package com.forgeandfable.domain.scraper

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Contract/schema that a custom JSON scraper configuration MUST
 * conform to.  Users paste raw JSON (or point to a URL) that matches
 * this structure; the [JsonScraperParser] validates and deserialises it.
 *
 * --- Example ---
 * ```json
 * {
 *   "name": "Fantasy Source",
 *   "version": "1.0.0",
 *   "baseUrl": "https://fantasy-api.example.com/v1",
 *   "auth": { "type": "api-key", "key": "abc123" },
 *   "endpoints": {
 *     "search": {
 *       "method": "GET",
 *       "path": "/search",
 *       "params": { "q": "{query}", "type": "book" },
 *       "headers": {},
 *       "responseMapping": {
 *         "itemsPath": "$.results",
 *         "titlePath": "$.title",
 *         "authorPath": "$.author",
 *         "coverUrlPath": "$.cover",
 *         "mediaTypePath": "$.format",
 *         "descriptionPath": "$.description"
 *       }
 *     },
 *     "metadata": {
 *       "method": "GET",
 *       "path": "/books/{id}",
 *       "params": {},
 *       "headers": {},
 *       "responseMapping": {
 *         "titlePath": "$.title",
 *         "authorPath": "$.author",
 *         "coverUrlPath": "$.cover_image",
 *         "mediaTypePath": "$.type",
 *         "descriptionPath": "$.synopsis"
 *       }
 *     }
 *   },
 *   "headers": {
 *     "User-Agent": "ForgeAndFable/1.0"
 *   }
 * }
 * ```
 *
 * --- Templates ---
 * `path`, `params`, and `body` values may embed placeholders, which are filled
 * per request. Headers are sent literally — no substitution runs on them.
 *
 * - `{query}` / `{QUERY}` — the search text the user typed, or the book title
 *   when a search runs from a book's detail page.
 * - `{title}` / `{TITLE}` — the same value as `{query}`, unless the engine was
 *   given a distinct title by the caller.
 * - `{author}` / `{AUTHOR}` — reserved; always substituted with an empty
 *   string. The author is used to rank results, never to fill a request.
 *
 * --- Scheduled sync ---
 * The periodic sync calls `search` with an empty query for every active
 * source, then inserts every item the endpoint returns (deduplicated by
 * source + source id, bounded by `pagination.maxPages` and
 * `pagination.maxTotalItems`). A source meant for sync should return a
 * sensible result set for an empty query — a "recent items" style endpoint —
 * rather than erroring or mirroring its whole catalogue.
 */
@Serializable
data class ScraperContract(
    val name: String,
    val version: String = "1.0.0",
    val description: String = "",
    val baseUrl: String,
    val auth: AuthConfig? = null,
    val endpoints: EndpointsConfig,
    val headers: Map<String, String> = emptyMap(),
)

@Serializable
data class AuthConfig(
    val type: AuthType,
    val key: String = "",
    val headerName: String = "Authorization",
    val tokenPrefix: String = "Bearer ",
    /** Opaque reference into [ScraperSecretStore]; never a credential value. */
    val secretRef: String? = null,
)

@Serializable
enum class AuthType {
    @SerialName("api-key") API_KEY,
    @SerialName("bearer") BEARER,
    @SerialName("basic") BASIC,
    @SerialName("none") NONE,
}

@Serializable
data class EndpointsConfig(
    val search: EndpointDef,
    val metadata: EndpointDef? = null,
    val trending: EndpointDef? = null,
    val newReleases: EndpointDef? = null,
)

@Serializable
data class EndpointDef(
    val method: HttpMethod = HttpMethod.GET,
    val path: String,
    val params: Map<String, String> = emptyMap(),
    val headers: Map<String, String> = emptyMap(),
    val body: String? = null,                          // for POST bodies
    val responseMapping: ResponseMapping,
    val pagination: PaginationConfig? = null,
)

@Serializable
enum class HttpMethod {
    @SerialName("GET") GET,
    @SerialName("POST") POST,
}

@Serializable
enum class PaginationStrategy {
    @SerialName("none") NONE,
    @SerialName("offset") OFFSET,
    @SerialName("page") PAGE,
    @SerialName("cursor") CURSOR,
}

@Serializable
data class PaginationConfig(
    val strategy: PaginationStrategy = PaginationStrategy.NONE,
    val paramName: String = "",
    val pageSize: Int = 20,
    val cursorPath: String? = null,
    val maxPages: Int = 50,
    val maxTotalItems: Int = 5000,
    val interRequestDelayMs: Long = 500L,
)

@Serializable
data class ResponseMapping(
    /** JSONPath expression for the root array of results */
    val itemsPath: String = "$",
    val titlePath: String = "$.title",
    val authorPath: String = "$.author",
    val coverUrlPath: String? = null,
    val mediaTypePath: String? = null,
    val mediaTypeValue: String? = null,
    val descriptionPath: String? = null,
    val formatPath: String? = null,
    val durationPath: String? = null,
    val pageCountPath: String? = null,
    val fileSizePath: String? = null,
    val postedDatePath: String? = null,
    val sourceLabelPath: String? = null,
    val serviceLabelPath: String? = null,
    val supportedServicesPath: String? = null,
    val resolverLabelPath: String? = null,
    val compatibilityLabelPath: String? = null,
    val qualityTierPath: String? = null,
    val qualityScorePath: String? = null,
    val debridCachePath: String? = null,
    val requiresTorBoxProPath: String? = null,
    val usenetOnlyPath: String? = null,
    val seedersPath: String? = null,
    val tagsPath: String? = null,
    val idPath: String = "$.id",
    val mediaUrlPath: String? = null,
    val remoteUrlPath: String? = null,
    val downloadUrlPath: String? = null,
)
