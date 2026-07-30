package com.forgeandfable.domain.scraper

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

object AdapterScraperConverter {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun convert(rawJson: String): ConversionResult {
        val providerConfig = runCatching {
            json.decodeFromString<InkAndEchoProviderConfig>(rawJson)
        }.getOrNull() ?: return ConversionResult.NotAdapterSchema

        val source = when {
            providerConfig.kind == "search" && providerConfig.search != null -> providerConfig.search
            providerConfig.adapters?.source != null -> providerConfig.adapters.source
            providerConfig.request != null && providerConfig.response != null ->
                SourceAdapter(providerConfig.request, providerConfig.response)
            else -> return ConversionResult.NotAdapterSchema
        }
        val requestUrl = source.request.url.trim()
        if (requestUrl.isBlank()) {
            return ConversionResult.Invalid("search.request.url is required")
        }

        val uri = runCatching { java.net.URI(requestUrl.prepareTemplateUrlForParsing()) }.getOrNull()
            ?: return ConversionResult.Invalid("source.request.url is not a valid URL")
        val scheme = uri.scheme ?: return ConversionResult.Invalid("source.request.url requires a scheme")
        val host = uri.host ?: return ConversionResult.Invalid("source.request.url requires a host")
        if (!scheme.equals("http", ignoreCase = true) && !scheme.equals("https", ignoreCase = true)) {
            return ConversionResult.Invalid("source.request.url must use HTTP or HTTPS")
        }
        val headerValidation = ScraperRequestPolicy.validateHeaders(source.request.headers)
        if (headerValidation is ScraperRequestPolicy.ValidationResult.Invalid) {
            return ConversionResult.Invalid(headerValidation.reason)
        }
        val baseUrl = "$scheme://$host${if (uri.port >= 0) ":${uri.port}" else ""}"
        val rawPath = uri.rawPath.takeUnless { it.isNullOrBlank() } ?: "/"
        val path = (uri.rawQuery?.let { "$rawPath?$it" } ?: rawPath).restoreTemplateUrl()

        val body = source.request.body?.let { element ->
            json.encodeToString(element)
                .replace("{QUERY}", "{query}")
                .replace("{TITLE}", "{query}")
                .replace("{title}", "{query}")
                .replace("{AUTHOR}", "")
                .replace("{author}", "")
        }

        val mapping = source.response.mapping
        val formatPath = (mapping.fileType ?: mapping.format)?.toPath()
        val mediaTypeValue = providerConfig.contentType
            ?: providerConfig.type?.takeIf { it.equals("torrent", ignoreCase = true) }?.let { "audiobook" }
            ?: when {
                mapping.audioUrl != null -> "audiobook"
                mapping.magnetUrl != null -> "audiobook"
                mapping.magnet != null -> "audiobook"
                mapping.ebookUrl != null -> "ebook"
                else -> null
            }
        val mediaUrlPath = listOfNotNull(
            mapping.audioUrl,
            mapping.ebookUrl,
            mapping.archiveUrl,
            mapping.magnet,
            mapping.infoHash,
            mapping.magnetUrl,
            mapping.downloadUrl,
            mapping.mediaUrl,
            mapping.remoteUrl,
            mapping.download,
            mapping.url,
            mapping.link,
        ).firstOrNull()
        val idPath = listOfNotNull(
            mediaUrlPath,
            mapping.infoHash,
            mapping.title,
        ).first()
        val contract = ScraperContract(
            name = providerConfig.name ?: providerConfig.label ?: providerConfig.id ?: "Ink & Echo Provider",
            version = providerConfig.version,
            description = providerConfig.description,
            baseUrl = baseUrl,
            endpoints = EndpointsConfig(
                search = EndpointDef(
                    method = source.request.method.toHttpMethod(),
                    path = path,
                    headers = source.request.headers,
                    body = body,
                    responseMapping = ResponseMapping(
                        itemsPath = source.response.resultsPath.toPath(),
                        titlePath = mapping.title.toPath(),
                        authorPath = mapping.author?.toPath() ?: "$.author",
                        coverUrlPath = (mapping.cover ?: mapping.coverUrl)?.toPath(),
                        mediaTypePath = mapping.mediaType?.toPath(),
                        mediaTypeValue = mediaTypeValue,
                        formatPath = formatPath,
                        fileSizePath = (mapping.sizeBytes ?: mapping.size)?.toPath(),
                        postedDatePath = (mapping.posted ?: mapping.date)?.toPath(),
                        sourceLabelPath = mapping.sourceLabel?.toPath(),
                        serviceLabelPath = mapping.serviceLabel?.toPath(),
                        supportedServicesPath = mapping.supportedServices?.toPath(),
                        resolverLabelPath = mapping.resolverLabel?.toPath(),
                        compatibilityLabelPath = mapping.compatibilityLabel?.toPath(),
                        qualityTierPath = mapping.qualityTier?.toPath(),
                        qualityScorePath = mapping.qualityScore?.toPath(),
                        debridCachePath = mapping.debridCache?.toPath(),
                        requiresTorBoxProPath = mapping.requiresTorBoxPro?.toPath(),
                        usenetOnlyPath = mapping.usenetOnly?.toPath(),
                        seedersPath = mapping.seeders?.toPath(),
                        tagsPath = mapping.tags?.toPath(),
                        idPath = idPath.toPath(),
                        mediaUrlPath = mediaUrlPath?.toPath(),
                    ),
                    pagination = source.pagination.toPaginationConfig(),
                ),
            ),
        )

        return ConversionResult.Converted(
            contract = contract,
            configJson = json.encodeToString(contract),
        )
    }

    private fun String.toPath(): String = if (startsWith("$")) this else "$.$this"

    private fun String.prepareTemplateUrlForParsing(): String =
        replace("{QUERY}", QUERY_PLACEHOLDER_TOKEN)
            .replace("{query}", QUERY_PLACEHOLDER_TOKEN)
            .replace("{TITLE}", QUERY_PLACEHOLDER_TOKEN)
            .replace("{title}", QUERY_PLACEHOLDER_TOKEN)
            .replace("{AUTHOR}", AUTHOR_PLACEHOLDER_TOKEN)
            .replace("{author}", AUTHOR_PLACEHOLDER_TOKEN)

    private fun String.restoreTemplateUrl(): String =
        replace(QUERY_PLACEHOLDER_TOKEN, "{query}")
            .replace(AUTHOR_PLACEHOLDER_TOKEN, "")

    private fun String.toHttpMethod(): HttpMethod = when (uppercase()) {
        "POST" -> HttpMethod.POST
        else -> HttpMethod.GET
    }

    private fun AdapterPagination?.toPaginationConfig(): PaginationConfig? {
        val adapter = this ?: return null
        val strategy = when (adapter.type.lowercase()) {
            "offset" -> PaginationStrategy.OFFSET
            "page" -> PaginationStrategy.PAGE
            "cursor" -> PaginationStrategy.CURSOR
            "none" -> PaginationStrategy.NONE
            else -> PaginationStrategy.NONE
        }
        val paramName = when (strategy) {
            PaginationStrategy.NONE -> ""
            PaginationStrategy.OFFSET -> adapter.offsetParam ?: adapter.paramName ?: "offset"
            PaginationStrategy.PAGE -> adapter.pageParam ?: adapter.paramName ?: "page"
            PaginationStrategy.CURSOR -> adapter.cursorParam ?: adapter.paramName ?: "cursor"
        }
        val cursorPath = adapter.cursorPath?.let { path ->
            if (path.startsWith("$")) path else "$.$path"
        }
        return PaginationConfig(
            strategy = strategy,
            paramName = paramName,
            pageSize = adapter.pageSize ?: 20,
            cursorPath = cursorPath,
            maxPages = adapter.maxPages ?: 50,
            maxTotalItems = adapter.maxTotalItems ?: 5000,
            interRequestDelayMs = adapter.delayMs ?: adapter.interRequestDelayMs ?: 500L,
        )
    }

    private const val QUERY_PLACEHOLDER_TOKEN = "forgefablequeryplaceholder"
    private const val AUTHOR_PLACEHOLDER_TOKEN = "forgefableauthorplaceholder"

    sealed interface ConversionResult {
        data object NotAdapterSchema : ConversionResult
        data class Invalid(val reason: String) : ConversionResult
        data class Converted(
            val contract: ScraperContract,
            val configJson: String,
        ) : ConversionResult
    }
}

@Serializable
private data class InkAndEchoProviderConfig(
    val kind: String? = null,
    val id: String? = null,
    val name: String? = null,
    val label: String? = null,
    val version: String = "1.0.0",
    val description: String = "",
    val contentType: String? = null,
    val type: String? = null,
    val search: SourceAdapter? = null,
    val request: AdapterRequest? = null,
    val response: AdapterResponse? = null,
    val adapters: AdapterCollection? = null,
)

@Serializable
private data class AdapterCollection(
    val source: SourceAdapter? = null,
)

@Serializable
private data class SourceAdapter(
    val request: AdapterRequest,
    val response: AdapterResponse,
    val pagination: AdapterPagination? = null,
)

@Serializable
private data class AdapterRequest(
    val method: String = "GET",
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: JsonElement? = null,
)

@Serializable
private data class AdapterResponse(
    val resultsPath: String,
    val mapping: AdapterMapping,
)

@Serializable
private data class AdapterPagination(
    val type: String = "none",
    val paramName: String? = null,
    val offsetParam: String? = null,
    val pageParam: String? = null,
    val cursorParam: String? = null,
    val cursorPath: String? = null,
    val pageSize: Int? = null,
    val maxPages: Int? = null,
    val maxTotalItems: Int? = null,
    val delayMs: Long? = null,
    val interRequestDelayMs: Long? = null,
)

@Serializable
private data class AdapterMapping(
    val title: String,
    val author: String? = null,
    val audioUrl: String? = null,
    val ebookUrl: String? = null,
    val archiveUrl: String? = null,
    val magnet: String? = null,
    val infoHash: String? = null,
    val url: String? = null,
    val magnetUrl: String? = null,
    val downloadUrl: String? = null,
    val mediaUrl: String? = null,
    val remoteUrl: String? = null,
    val download: String? = null,
    val link: String? = null,
    val format: String? = null,
    val fileType: String? = null,
    val size: String? = null,
    val sizeBytes: String? = null,
    val seeders: String? = null,
    val date: String? = null,
    val posted: String? = null,
    val debridCache: String? = null,
    val tags: String? = null,
    val qualityScore: String? = null,
    val qualityTier: String? = null,
    val sourceLabel: String? = null,
    val mediaType: String? = null,
    val supportedServices: String? = null,
    val resolverLabel: String? = null,
    val serviceLabel: String? = null,
    val compatibilityLabel: String? = null,
    val requiresTorBoxPro: String? = null,
    val usenetOnly: String? = null,
    val cover: String? = null,
    val coverUrl: String? = null,
)
