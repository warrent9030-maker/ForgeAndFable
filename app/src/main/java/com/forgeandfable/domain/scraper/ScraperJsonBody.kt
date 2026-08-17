package com.forgeandfable.domain.scraper

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/**
 * Parses scraper HTTP bodies as JSON, with a clear failure when the provider
 * returned an HTML page (common for site mirrors that are not JSON APIs).
 */
object ScraperJsonBody {

    fun parse(body: String, json: Json = DEFAULT_JSON): JsonElement {
        val trimmed = body.trimStart()
        if (looksLikeHtml(trimmed)) {
            throw IllegalStateException(HTML_INSTEAD_OF_JSON_MESSAGE)
        }
        return try {
            json.parseToJsonElement(body)
        } catch (e: Exception) {
            throw IllegalStateException(
                "JSON parse failed: ${e.message ?: e.javaClass.simpleName}",
                e,
            )
        }
    }

    fun looksLikeHtml(body: String): Boolean {
        val sample = body.trimStart().take(512).lowercase()
        if (sample.isEmpty()) return false
        return sample.startsWith("<!doctype html") ||
            sample.startsWith("<html") ||
            sample.startsWith("<head") ||
            sample.startsWith("<body") ||
            (sample.startsWith("<?xml") && sample.contains("<html"))
    }

    const val HTML_INSTEAD_OF_JSON_MESSAGE =
        "Source returned an HTML web page instead of JSON. " +
            "Use a JSON API scraper config, not a website mirror URL."

    private val DEFAULT_JSON = Json { ignoreUnknownKeys = true }
}
