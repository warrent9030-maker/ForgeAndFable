package com.forgeandfable.domain.scraper

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ScraperConfigEntity
import com.forgeandfable.data.local.entity.withSourceQuality
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.MediaFormat
import com.forgeandfable.domain.model.MediaType
import com.forgeandfable.domain.model.TorBoxSourceIdentity
import com.forgeandfable.domain.player.DebridCacheHints
import com.forgeandfable.domain.search.HtmlEntities
import com.forgeandfable.domain.search.SourceQuality
import com.forgeandfable.domain.search.SourceResultRanker
import com.forgeandfable.security.SensitiveDataRedactor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.logging.Logger
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * The core engine that:
 * 1. Takes a [ScraperContract] (parsed from user-supplied JSON).
 * 2. Fetches data from the configured endpoints via OkHttp.
 * 3. Maps responses to [LibraryItemEntity] records using the contract's
 *    [ResponseMapping].
 * 4. Returns items ready for Room insertion.
 */
class ScraperEngine(
    httpClient: okhttp3.OkHttpClient,
    private val allowPrivateHosts: Boolean = false,
    private val secretStore: ScraperSecretStore = EmptyScraperSecretStore,
) {
    // Rebuild so a caller cannot opt into following redirects. The first URL is
    // validated for HTTPS/public hosts; a 302 to a private address must not bypass that.
    private val httpClient = httpClient.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val json = Json { ignoreUnknownKeys = true }
    private val logger = Logger.getLogger(ScraperEngine::class.java.name)

    /**
     * Execute a search against the given scraper configuration.
     *
     * @param config   The saved Room entity whose [configJson] holds the contract.
     * @param query    The user's search term. Fills `{query}` and is the `{TITLE}` fallback.
     * @param title    Book title, when the caller has it separate from [query].
     * @param author   Book author. Used only to rank results; `{AUTHOR}` is always empty.
     * @param maxPages Caps a paginated endpoint below its configured page count.
     * @return         List of parsed library items (not yet persisted).
     */
    suspend fun search(
        config: ScraperConfigEntity,
        query: String,
        title: String? = null,
        author: String? = null,
        maxPages: Int? = null,
    ): Result<List<LibraryItemEntity>> {
        val values = TemplateValues.resolve(query, title)
        return executeSearch(config, values, maxPages).map { items ->
            SourceResultRanker.rank(
                items,
                values.title,
                author,
                LibraryItemEntity::title,
                LibraryItemEntity::author,
            )
        }
    }

    private suspend fun executeSearch(
        config: ScraperConfigEntity,
        values: TemplateValues,
        maxPages: Int?,
    ): Result<List<LibraryItemEntity>> = cancellableResult {
        val contract = JsonScraperParser.parse(config.configJson)
            ?: throw IllegalArgumentException("Invalid source config JSON")
        fetchEndpoint(contract, contract.endpoints.search, config, values, maxPages)
    }

    /**
     * Whether the search endpoint sends the free-text `{query}`, as opposed to only
     * `{TITLE}`/`{AUTHOR}`. An unreadable contract counts as true, so callers err
     * toward sending a request rather than skipping one.
     */
    fun searchUsesQueryText(config: ScraperConfigEntity): Boolean {
        val search = JsonScraperParser.parse(config.configJson)?.endpoints?.search ?: return true
        return sequenceOf(search.path, search.body.orEmpty())
            .plus(search.params.keys)
            .plus(search.params.values)
            .any { it.contains("{query}", ignoreCase = true) }
    }

    /**
     * Fetch the source's configured browse feed for background synchronisation.
     * Search-only contracts deliberately return an empty result: sending an
     * empty query to their search endpoint commonly produces a 400 response.
     */
    suspend fun sync(config: ScraperConfigEntity): Result<SyncBatch> = cancellableResult {
        val contract = JsonScraperParser.parse(config.configJson)
            ?: throw IllegalArgumentException("Invalid source config JSON")
        val endpoint = sequenceOf(contract.endpoints.newReleases, contract.endpoints.trending)
            .filterNotNull()
            .firstOrNull { !it.requiresNonEmptyQuery() }
        if (endpoint == null) {
            SyncBatch(emptyList(), attempted = false)
        } else {
            SyncBatch(fetchEndpoint(contract, endpoint, config, TemplateValues.resolve("", null)), attempted = true)
        }
    }

    data class SyncBatch(val items: List<LibraryItemEntity>, val attempted: Boolean)

    private suspend inline fun <T> cancellableResult(crossinline block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Result.failure(error)
    }

    private suspend fun fetchEndpoint(
        contract: ScraperContract,
        endpoint: EndpointDef,
        config: ScraperConfigEntity,
        values: TemplateValues,
        maxPagesOverride: Int? = null,
    ): List<LibraryItemEntity> {
        val pagination = endpoint.pagination
            ?.normalized()
            ?.let { pagination -> maxPagesOverride?.let { pagination.copy(maxPages = it.coerceIn(1, pagination.maxPages)) } ?: pagination }
            ?.takeUnless { it.strategy == PaginationStrategy.NONE }

        return if (pagination == null) {
            fetchPage(
                contract = contract,
                endpoint = endpoint,
                config = config,
                values = values,
                pageParams = emptyMap(),
            ).items
        } else {
            fetchPaginated(
                contract = contract,
                endpoint = endpoint,
                config = config,
                values = values,
                pagination = pagination,
            )
        }
    }

    private fun EndpointDef.requiresNonEmptyQuery(): Boolean =
        sequenceOf(path, body.orEmpty())
            .plus(params.keys)
            .plus(params.values)
            .any { value ->
                value.contains("{query}", ignoreCase = true) ||
                    value.contains("{title}", ignoreCase = true)
            }

    // ── Private helpers ──────────────────────────────────────────

    private suspend fun fetchPaginated(
        contract: ScraperContract,
        endpoint: EndpointDef,
        config: ScraperConfigEntity,
        values: TemplateValues,
        pagination: PaginationConfig,
    ): List<LibraryItemEntity> {
        val accumulated = mutableListOf<LibraryItemEntity>()
        val seen = linkedSetOf<String>()
        var pageIndex = 0
        var cursor: String? = null

        while (pageIndex < pagination.maxPages && accumulated.size < pagination.maxTotalItems) {
            val pageParams = pageParamsFor(pagination, pageIndex, cursor)
            val page = try {
                fetchPage(
                    contract = contract,
                    endpoint = endpoint,
                    config = config,
                    values = values,
                    pageParams = pageParams,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (pageIndex == 0) throw e
                logger.warning(
                    "Scraper ${contract.name} page ${pageIndex + 1} failed; returning partial results: " +
                        SensitiveDataRedactor.redactMessage(e.message),
                )
                break
            }

            if (page.items.isEmpty()) break

            page.items.forEach { item ->
                val key = "${item.source.name}:${item.sourceId}"
                if (seen.add(key)) {
                    accumulated += item
                }
            }

            if (accumulated.size >= pagination.maxTotalItems) {
                logger.warning("Scraper ${contract.name} stopped at maxTotalItems=${pagination.maxTotalItems}")
                return accumulated.take(pagination.maxTotalItems)
            }

            val nextCursor = if (pagination.strategy == PaginationStrategy.CURSOR) {
                extractCursor(page.rootJson, pagination.cursorPath.orEmpty())
            } else {
                null
            }
            pageIndex += 1

            val shouldContinue = when (pagination.strategy) {
                PaginationStrategy.NONE -> false
                PaginationStrategy.OFFSET,
                PaginationStrategy.PAGE -> true
                PaginationStrategy.CURSOR -> nextCursor != null
            }
            if (!shouldContinue) break

            cursor = nextCursor
            if (pageIndex >= pagination.maxPages) {
                logger.warning("Scraper ${contract.name} stopped at maxPages=${pagination.maxPages}")
                break
            }

            val delayMs = max(pagination.interRequestDelayMs, page.retryAfterDelayMs ?: 0L)
            if (delayMs > 0L) delay(delayMs)
        }

        return accumulated
    }

    private suspend fun fetchPage(
        contract: ScraperContract,
        endpoint: EndpointDef,
        config: ScraperConfigEntity,
        values: TemplateValues,
        pageParams: Map<String, String>,
    ): PageFetchResult {
        val url = buildUrl(contract.baseUrl, endpoint.path, endpoint.params, values, pageParams)
        validateRequestTarget(url)
        val request = buildRequest(
            contract = contract,
            endpoint = endpoint,
            url = url,
            values = values,
            allowInlineCredential = config.id <= 0L,
        )

        httpClient.newCall(request).awaitBody().let { response ->
            if (response.isRedirect) {
                throw IOException("Source redirects are not allowed")
            }
            if (!response.isSuccessful) {
                throw Exception("HTTP ${response.code}: ${response.message}")
            }

            val body = response.body ?: throw Exception("Empty response body")
            val rootJson = ScraperJsonBody.parse(body, json)

            val items = resolveJsonPath(rootJson, endpoint.responseMapping.itemsPath)?.let {
                it.jsonArray
            } ?: throw Exception("Items path '${endpoint.responseMapping.itemsPath}' not found")

            return PageFetchResult(
                items = items.mapNotNull { element ->
                    mapToLibraryItem(element, endpoint.responseMapping, config, contract)
                },
                rootJson = rootJson,
                retryAfterDelayMs = response.retryAfter?.toRetryAfterDelayMs(),
            )
        }
    }

    private fun buildUrl(
        baseUrl: String,
        path: String,
        params: Map<String, String>,
        values: TemplateValues,
        pageParams: Map<String, String> = emptyMap(),
    ): String {
        val normalizedBaseUrl = baseUrl.trimEnd('/') + "/"
        val base = normalizedBaseUrl.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("Source baseUrl is not a valid HTTP URL")
        val templatedPath = path.toUrlTemplate()
        val resolved = base.resolve(templatedPath.trimStart('/'))
            ?: throw IllegalArgumentException("Source endpoint path is not a valid URL")
        val builder = resolved.newBuilder().query(null)
        resolved.pathSegments.forEachIndexed { index, segment ->
            if (segment.hasUrlTemplateToken()) {
                builder.setPathSegment(index, segment.applyUrlTokens(values))
            }
        }
        repeat(resolved.querySize) { index ->
            val name = resolved.queryParameterName(index).applyUrlTokens(values)
            val value = resolved.queryParameterValue(index)?.applyUrlTokens(values)
            builder.addQueryParameter(name, value)
        }
        params.forEach { (key, value) ->
            builder.addQueryParameter(key, substituteTemplate(value, values))
        }
        pageParams.forEach { (key, value) ->
            builder.setQueryParameter(key, value)
        }
        return builder.build().toString()
    }

    private fun pageParamsFor(
        pagination: PaginationConfig,
        pageIndex: Int,
        cursor: String?,
    ): Map<String, String> {
        val paramName = pagination.paramName
        return when (pagination.strategy) {
            PaginationStrategy.NONE -> emptyMap()
            PaginationStrategy.OFFSET -> mapOf(paramName to (pageIndex * pagination.pageSize).toString())
            PaginationStrategy.PAGE -> mapOf(paramName to (pageIndex + 1).toString())
            PaginationStrategy.CURSOR -> cursor?.let { mapOf(paramName to it) } ?: emptyMap()
        }
    }

    private fun PaginationConfig.normalized(): PaginationConfig =
        copy(
            pageSize = pageSize.coerceIn(1, 1000),
            maxPages = maxPages.coerceIn(1, 200),
            maxTotalItems = maxTotalItems.coerceIn(1, 50_000),
            interRequestDelayMs = interRequestDelayMs.coerceAtLeast(0L),
        )

    private fun extractCursor(rootJson: JsonElement, cursorPath: String): String? {
        val cursor = resolveJsonPath(rootJson, cursorPath)?.let { element ->
            when (element) {
                is JsonPrimitive -> element.contentOrNull
                else -> element.toString()
            }
        }?.trim()
        return cursor?.takeUnless {
            it.isBlank() || it.equals("null", ignoreCase = true)
        }
    }

    private fun String.toRetryAfterDelayMs(): Long? {
        val trimmed = trim()
        trimmed.toLongOrNull()?.let { return (it * 1000L).coerceAtLeast(0L) }
        return runCatching {
            val retryAt = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
            val now = ZonedDateTime.now(retryAt.zone)
            java.time.Duration.between(now, retryAt).toMillis().coerceAtLeast(0L)
        }.getOrNull()
    }

    private fun validateRequestTarget(url: String) {
        when (val validation = ScraperRequestPolicy.validateHttpUrl(url, allowPrivateHosts)) {
            is ScraperRequestPolicy.ValidationResult.Invalid -> throw IllegalArgumentException(validation.reason)
            ScraperRequestPolicy.ValidationResult.Valid -> Unit
        }
    }

    private suspend fun buildRequest(
        contract: ScraperContract,
        endpoint: com.forgeandfable.domain.scraper.EndpointDef,
        url: String,
        values: TemplateValues,
        allowInlineCredential: Boolean,
    ): okhttp3.Request {
        val builder = okhttp3.Request.Builder().url(url)
        listOf(contract.headers, endpoint.headers).forEach { headers ->
            when (val validation = ScraperRequestPolicy.validateHeaders(headers)) {
                is ScraperRequestPolicy.ValidationResult.Invalid -> throw IllegalArgumentException(validation.reason)
                ScraperRequestPolicy.ValidationResult.Valid -> Unit
            }
        }

        // Global headers
        contract.headers.forEach { (k, v) -> builder.addHeader(k, v) }
        // Per-endpoint headers
        endpoint.headers.forEach { (k, v) -> builder.addHeader(k, v) }
        // Auth header
        contract.auth?.let { auth ->
            val credential = when {
                auth.type == AuthType.NONE -> null
                auth.secretRef != null -> secretStore.get(auth.secretRef)
                // An id-less entity is a transient preview/configuration. Inline credentials
                // are accepted only for that transient use; persisted entities must migrate to
                // the encrypted store before requests are made.
                else -> auth.key.takeIf { allowInlineCredential && it.isNotBlank() }
            }
            when (auth.type) {
                com.forgeandfable.domain.scraper.AuthType.API_KEY -> {
                    builder.addHeader(auth.headerName, credentialRequired(credential))
                }
                com.forgeandfable.domain.scraper.AuthType.BEARER -> {
                    builder.addHeader(auth.headerName, "${auth.tokenPrefix}${credentialRequired(credential)}")
                }
                com.forgeandfable.domain.scraper.AuthType.BASIC -> {
                    builder.addHeader(auth.headerName, "Basic ${credentialRequired(credential)}")
                }
                com.forgeandfable.domain.scraper.AuthType.NONE -> { /* no-op */ }
            }
        }

        when (endpoint.method) {
            com.forgeandfable.domain.scraper.HttpMethod.GET -> builder.get()
            com.forgeandfable.domain.scraper.HttpMethod.POST -> {
                val body = endpoint.body?.let { substituteTemplate(it, values) }?.trim()
                    ?: ""
                val mediaType = builderHeadersContentType(endpoint.headers)
                    ?.toMediaTypeOrNull()
                builder.post(body.toRequestBody(mediaType))
            }
        }

        return builder.build()
    }

    private fun credentialRequired(credential: String?): String =
        credential?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException(ScraperConfigSecurity.CREDENTIAL_REQUIRED_MESSAGE)

    private fun builderHeadersContentType(headers: Map<String, String>): String? =
        headers.entries.firstOrNull { (key, _) ->
            key.equals("Content-Type", ignoreCase = true)
        }?.value

    /** Naïve JSONPath resolver — only handles `$.key.subkey` and `$[index]`. */
    private fun resolveJsonPath(element: JsonElement, path: String): JsonElement? {
        if (path == "$" || path.isBlank()) return element
        val parts = path.removePrefix("$").removePrefix(".").split(".")
        var current: JsonElement = element
        for (part in parts) {
            current = when {
                part.startsWith("[") && part.endsWith("]") -> {
                    val idx = part.removeSurrounding("[", "]").toIntOrNull() ?: return null
                    (current as? JsonArray)?.getOrNull(idx) ?: return null
                }
                else -> {
                    (current as? JsonObject)?.get(part) ?: return null
                }
            }
        }
        return current
    }

    private fun mapToLibraryItem(
        element: JsonElement,
        mapping: com.forgeandfable.domain.scraper.ResponseMapping,
        config: ScraperConfigEntity,
        contract: ScraperContract,
    ): LibraryItemEntity? {
        val baseUrl = contract.baseUrl
        val obj = element as? JsonObject ?: return null
        val title = resolveJsonPath(obj, mapping.titlePath)
            ?.jsonPrimitive
            ?.content
            ?.let(HtmlEntities::decode)
            ?: return null

        val author = resolveJsonPath(obj, mapping.authorPath)
            ?.jsonPrimitive
            ?.content
            ?.let(HtmlEntities::decode)
            ?: "Unknown"
        val description = mapping.descriptionPath?.let { resolveJsonPath(obj, it)?.jsonPrimitive?.content } ?: ""
        val coverUrl = mapping.coverUrlPath
            ?.let { resolveJsonPath(obj, it)?.jsonPrimitive?.content }
            ?.let { resolveAgainstBaseUrl(baseUrl, it) }
        val id = resolveJsonPath(obj, mapping.idPath)?.jsonPrimitive?.content ?: title.hashCode().toString()
        val mediaUrl = resolveMediaUrl(obj, mapping)
            ?.let { normalizeDownloadUrl(it) }
            ?.let { resolveAgainstBaseUrl(baseUrl, it) }
        val source = if (isTorBoxBackedResult(config, contract, id, mediaUrl)) {
            ContentSource.TORBOX
        } else {
            ContentSource.CUSTOM_SCRAPER
        }

        val mediaTypeStr = mapping.mediaTypePath?.let { resolveJsonPath(obj, it)?.jsonPrimitive?.content }
            ?: mapping.mediaTypeValue
        val formatStr = mapping.formatPath?.let { resolveJsonPath(obj, it)?.jsonPrimitive?.content }

        val mediaType = when {
            mediaTypeStr?.contains("audio", ignoreCase = true) == true -> MediaType.AUDIOBOOK
            else -> MediaType.EBOOK
        }
        val format = when {
            formatStr?.contains("epub", ignoreCase = true) == true -> MediaFormat.EPUB
            formatStr?.contains("pdf", ignoreCase = true) == true -> MediaFormat.PDF
            formatStr?.contains("mp3", ignoreCase = true) == true -> MediaFormat.MP3
            formatStr?.contains("m4b", ignoreCase = true) == true -> MediaFormat.M4B
            formatStr?.contains("m4a", ignoreCase = true) == true -> MediaFormat.M4A
            formatStr?.contains("aac", ignoreCase = true) == true -> MediaFormat.AAC
            formatStr?.contains("ogg", ignoreCase = true) == true -> MediaFormat.OGG
            formatStr?.contains("flac", ignoreCase = true) == true -> MediaFormat.FLAC
            mediaType == MediaType.AUDIOBOOK -> MediaFormat.MP3
            else -> MediaFormat.EPUB
        }

        val duration = mapping.durationPath?.let { resolveJsonPath(obj, it)?.jsonPrimitive?.content?.toLongOrNull() } ?: 0L
        val pages = mapping.pageCountPath?.let { resolveJsonPath(obj, it)?.jsonPrimitive?.content?.toIntOrNull() } ?: 0
        val fileSize = mapping.fileSizePath?.let { resolveStringPath(obj, it)?.toLongOrNull() } ?: 0L
        val sourceDetails = buildSourceDetails(obj, mapping)
        val itemDescription = description.ifBlank { sourceDetails }
        val sourceQuality = SourceQuality.parse(
            scoreRaw = mapping.qualityScorePath?.let { resolveDisplayPath(obj, it) },
            tierRaw = mapping.qualityTierPath?.let { resolveDisplayPath(obj, it) },
        )

        return LibraryItemEntity(
            title = title,
            author = author,
            description = itemDescription,
            coverUrl = coverUrl,
            mediaType = mediaType,
            format = format,
            source = source,
            sourceId = "$id",
            fileSize = fileSize,
            durationMs = duration,
            pageCount = pages,
            remoteUrl = mediaUrl ?: coverUrl,
        ).withSourceQuality(sourceQuality)
    }

    private fun buildSourceDetails(
        obj: JsonObject,
        mapping: com.forgeandfable.domain.scraper.ResponseMapping,
    ): String {
        val details = mutableListOf<String>()
        addDistinct(details, mapping.serviceLabelPath?.let { resolveDisplayPath(obj, it) })
        addDistinct(details, mapping.supportedServicesPath?.let { resolveDisplayPath(obj, it) })
        addDistinct(details, mapping.sourceLabelPath?.let { resolveDisplayPath(obj, it) })
        addDistinct(details, mapping.resolverLabelPath?.let { resolveDisplayPath(obj, it) })
        addDistinct(details, mapping.compatibilityLabelPath?.let { resolveDisplayPath(obj, it) })
        addDistinct(details, mapping.qualityTierPath?.let { resolveDisplayPath(obj, it) })
        mapping.qualityScorePath
            ?.let { resolveDisplayPath(obj, it) }
            ?.let { addDistinct(details, "Score $it") }
        mapping.debridCachePath
            ?.let { path -> DebridCacheHints.fromJsonElement(resolveJsonPath(obj, path)) }
            ?.labels()
            ?.forEach { addDistinct(details, it) }
        mapping.requiresTorBoxProPath
            ?.let { resolveBooleanPath(obj, it) }
            ?.takeIf { it }
            ?.let { addDistinct(details, "TorBox Pro") }
        mapping.usenetOnlyPath
            ?.let { resolveBooleanPath(obj, it) }
            ?.takeIf { it }
            ?.let { addDistinct(details, "Usenet") }
        mapping.seedersPath
            ?.let { resolveStringPath(obj, it)?.toIntOrNull() }
            ?.takeIf { it > 0 }
            ?.let { addDistinct(details, "$it seeders") }
        addDistinct(details, mapping.fileSizePath?.let { resolveStringPath(obj, it)?.toLongOrNull() }?.let { formatBytes(it) })
        addDistinct(details, mapping.postedDatePath?.let { resolveDisplayPath(obj, it) }?.let { "Posted $it" })
        mapping.tagsPath
            ?.let { resolveDisplayPath(obj, it) }
            ?.split(",", "•")
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            ?.take(3)
            ?.forEach { addDistinct(details, it) }

        return details.joinToString(" • ")
    }

    private fun addDistinct(details: MutableList<String>, value: String?) {
        val cleaned = value?.trim()?.takeIf { it.isNotBlank() } ?: return
        if (details.none { it.equals(cleaned, ignoreCase = true) }) {
            details += cleaned
        }
    }

    private fun resolveDisplayPath(obj: JsonObject, path: String): String? {
        val element = resolveJsonPath(obj, path) ?: return null
        return when (element) {
            is JsonArray -> element.mapNotNull { it.displayText() }.joinToString(", ")
            else -> element.displayText()
        }?.trim()?.takeIf { it.isNotBlank() }
    }

    private fun JsonElement.displayText(): String? =
        when (this) {
            is JsonPrimitive -> contentOrNull
            is JsonArray -> mapNotNull { it.displayText() }.joinToString(", ")
            else -> null
        }

    private fun resolveBooleanPath(obj: JsonObject, path: String): Boolean? {
        val primitive = resolveJsonPath(obj, path)?.primitiveOrNull() ?: return null
        primitive.booleanOrNull?.let { return it }
        return when (primitive.contentOrNull?.trim()?.lowercase()) {
            "true", "yes", "y", "1", "cached" -> true
            "false", "no", "n", "0", "uncached", "not cached" -> false
            else -> null
        }
    }

    private fun JsonElement.primitiveOrNull(): JsonPrimitive? = this as? JsonPrimitive

    private fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        val gb = mb / 1024.0
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.1f GB", gb)
        } else {
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    private fun isTorBoxBackedResult(
        config: ScraperConfigEntity,
        contract: ScraperContract,
        sourceId: String,
        mediaUrl: String?,
    ): Boolean {
        val hasTorBoxResultTarget = TorBoxSourceIdentity.isTorBoxDirectUrl(mediaUrl) ||
            TorBoxSourceIdentity.hasTorBoxSourceId(sourceId)
        return hasTorBoxResultTarget &&
            (
                TorBoxSourceIdentity.isClearlyTorBoxBacked(
                    config.name,
                    config.description,
                    config.sourceUrl,
                    contract.name,
                    contract.description,
                    contract.baseUrl,
                ) ||
                    TorBoxSourceIdentity.hasTorBoxSourceId(sourceId)
                )
    }

    private fun resolveMediaUrl(
        obj: JsonObject,
        mapping: com.forgeandfable.domain.scraper.ResponseMapping,
    ): String? {
        val explicitPaths = listOfNotNull(
            mapping.mediaUrlPath,
            mapping.remoteUrlPath,
            mapping.downloadUrlPath,
        )

        return explicitPaths.firstNotNullOfOrNull { path ->
            resolveStringPath(obj, path)
        } ?: DEFAULT_MEDIA_URL_PATHS.firstNotNullOfOrNull { path ->
            resolveStringPath(obj, path)
        }
    }

    private fun resolveStringPath(obj: JsonObject, path: String): String? =
        resolveJsonPath(obj, path)
            ?.primitiveOrNull()
            ?.content
            ?.trim()
            ?.takeIf { it.isNotBlank() }

    /**
     * If the URL is a bare infoHash (40-char hex string, no scheme),
     * convert it to a magnet link so it routes through TorBox.
     */
    private fun normalizeDownloadUrl(url: String): String {
        val trimmed = url.trim()
        if (INFO_HASH_REGEX.matches(trimmed)) {
            return "magnet:?xt=urn:btih:$trimmed"
        }
        return trimmed
    }

    private fun resolveAgainstBaseUrl(baseUrl: String, url: String): String {
        val trimmedUrl = url.trim()
        if (trimmedUrl.toHttpUrlOrNull() != null || URI_SCHEME_REGEX.containsMatchIn(trimmedUrl)) {
            return trimmedUrl
        }

        return baseUrl.toHttpUrlOrNull()
            ?.resolve(trimmedUrl)
            ?.toString()
            ?: trimmedUrl
    }

    private fun substituteTemplate(value: String, values: TemplateValues): String =
        value.replace("{query}", values.query)
            .replace("{QUERY}", values.query)
            .replace("{TITLE}", values.title)
            .replace("{title}", values.title)
            .replace("{AUTHOR}", "")
            .replace("{author}", "")

    private fun String.toUrlTemplate(): String =
        replace("{query}", QUERY_PLACEHOLDER_TOKEN)
            .replace("{QUERY}", QUERY_PLACEHOLDER_TOKEN)
            .replace("{TITLE}", TITLE_PLACEHOLDER_TOKEN)
            .replace("{title}", TITLE_PLACEHOLDER_TOKEN)
            .replace("{AUTHOR}", AUTHOR_PLACEHOLDER_TOKEN)
            .replace("{author}", AUTHOR_PLACEHOLDER_TOKEN)

    private fun String.hasUrlTemplateToken(): Boolean =
        contains(QUERY_PLACEHOLDER_TOKEN) ||
            contains(TITLE_PLACEHOLDER_TOKEN) ||
            contains(AUTHOR_PLACEHOLDER_TOKEN)

    private fun String.applyUrlTokens(values: TemplateValues): String =
        replace(QUERY_PLACEHOLDER_TOKEN, values.query)
            .replace(TITLE_PLACEHOLDER_TOKEN, values.title)
            .replace(AUTHOR_PLACEHOLDER_TOKEN, "")

    private data class TemplateValues(
        val query: String,
        val title: String,
    ) {
        companion object {
            fun resolve(query: String, title: String?): TemplateValues {
                val structuredTitle = title?.trim()?.takeIf { it.isNotEmpty() }
                return TemplateValues(
                    query = query,
                    title = structuredTitle ?: query,
                )
            }
        }
    }

    private data class PageFetchResult(
        val items: List<LibraryItemEntity>,
        val rootJson: JsonElement,
        val retryAfterDelayMs: Long?,
    )

    private companion object {
        private const val QUERY_PLACEHOLDER_TOKEN = "__FORGE_FABLE_QUERY__"
        private const val TITLE_PLACEHOLDER_TOKEN = "__FORGE_FABLE_TITLE__"
        private const val AUTHOR_PLACEHOLDER_TOKEN = "__FORGE_FABLE_AUTHOR__"
        private val URI_SCHEME_REGEX = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
        private val INFO_HASH_REGEX = Regex("^[0-9a-fA-F]{40}$")
        private val DEFAULT_MEDIA_URL_PATHS = listOf(
            "$.downloadUrl",
            "$.download_url",
            "$.mediaUrl",
            "$.media_url",
            "$.remoteUrl",
            "$.remote_url",
            "$.infoHash",
            "$.info_hash",
            "$.magnetUrl",
            "$.magnet_url",
            "$.magnet",
            "$.url",
            "$.link",
        )
    }
}

private fun okhttp3.ResponseBody.safeString(maxBytes: Long): String {
    if (contentLength() > maxBytes) {
        throw IOException("Source response is too large")
    }

    val bytes = byteStream().use { input ->
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        val output = java.io.ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) throw IOException("Source response is too large")
            output.write(buffer, 0, read)
        }
        output.toByteArray()
    }
    return bytes.toString(contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8)
}

/**
 * Reads the complete response on OkHttp's dispatcher before resuming the
 * coroutine. This keeps cancellation attached while the body is being read
 * and closes the response on every path.
 */
private data class FetchedResponse(
    val code: Int,
    val message: String,
    val isRedirect: Boolean,
    val retryAfter: String?,
    val body: String?,
) {
    val isSuccessful: Boolean get() = code in 200..299
}

private suspend fun Call.awaitBody(): FetchedResponse = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWith(Result.failure(e))
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                val body = response.body?.safeString(ScraperRequestPolicy.MAX_RESPONSE_BYTES)
                val fetched = FetchedResponse(
                    code = response.code,
                    message = response.message,
                    isRedirect = response.isRedirect,
                    retryAfter = response.header("Retry-After"),
                    body = body,
                )
                if (continuation.isActive) {
                    continuation.resumeWith(Result.success(fetched))
                }
            } catch (error: Throwable) {
                if (continuation.isActive) continuation.resumeWith(Result.failure(error))
            } finally {
                response.close()
            }
        }
    })
}
