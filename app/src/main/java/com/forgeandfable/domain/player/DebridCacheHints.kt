package com.forgeandfable.domain.player

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

enum class DebridCacheProvider {
    TORBOX,
    REAL_DEBRID,
}

data class DebridCacheHints(
    val torBox: Boolean? = null,
    val realDebrid: Boolean? = null,
) {
    fun labels(): List<String> {
        val specific = buildList {
            if (torBox == true) add(TORBOX_CACHED_LABEL)
            if (realDebrid == true) add(REAL_DEBRID_CACHED_LABEL)
        }
        if (specific.isNotEmpty()) return specific
        return when {
            torBox == false || realDebrid == false -> listOf(NOT_CACHED_LABEL)
            else -> emptyList()
        }
    }

    /**
     * Scored once, not once per provider: being cached on both TorBox and
     * Real-Debrid starts no faster than being cached on one, so it must not
     * outrank a single-provider hit by twice the margin.
     */
    fun cacheScoreBoost(torBoxEnabled: Boolean, realDebridEnabled: Boolean): Int =
        if (isCachedOnEnabledProvider(torBoxEnabled, realDebridEnabled)) CACHE_SCORE_BOOST else 0

    fun isCachedOnEnabledProvider(torBoxEnabled: Boolean, realDebridEnabled: Boolean): Boolean =
        preferredProvider(torBoxEnabled, realDebridEnabled) != null

    fun preferredProvider(
        torBoxEnabled: Boolean,
        realDebridEnabled: Boolean,
    ): DebridCacheProvider? = when {
        realDebridEnabled && realDebrid == true -> DebridCacheProvider.REAL_DEBRID
        torBoxEnabled && torBox == true -> DebridCacheProvider.TORBOX
        else -> null
    }

    companion object {
        const val TORBOX_CACHED_LABEL = "TorBox cached"
        const val REAL_DEBRID_CACHED_LABEL = "Real-Debrid cached"
        const val CACHED_LABEL = "Cached"
        const val NOT_CACHED_LABEL = "Not cached"
        const val CACHE_SCORE_BOOST = 40

        fun fromJsonElement(element: JsonElement?): DebridCacheHints {
            if (element == null) return DebridCacheHints()
            return when (element) {
                is JsonPrimitive -> fromPrimitive(element)
                is JsonObject -> fromObject(element)
                else -> DebridCacheHints()
            }
        }

        fun fromDescription(description: String): DebridCacheHints {
            val normalized = description.lowercase()
            val torBox = when {
                normalized.contains(TORBOX_CACHED_LABEL.lowercase()) -> true
                else -> null
            }
            val realDebrid = when {
                normalized.contains(REAL_DEBRID_CACHED_LABEL.lowercase()) -> true
                else -> null
            }
            if (torBox != null || realDebrid != null) {
                return DebridCacheHints(torBox = torBox, realDebrid = realDebrid)
            }
            return when {
                normalized.contains(NOT_CACHED_LABEL.lowercase()) ->
                    DebridCacheHints(torBox = false, realDebrid = false)
                Regex("""(^|[•|,]\s*|\s)${CACHED_LABEL.lowercase()}($|\s|[•|,])""")
                    .containsMatchIn(normalized) ->
                    DebridCacheHints(torBox = true, realDebrid = true)
                else -> DebridCacheHints()
            }
        }

        private fun fromPrimitive(primitive: JsonPrimitive): DebridCacheHints {
            primitive.booleanOrNull?.let { cached ->
                return DebridCacheHints(torBox = cached, realDebrid = cached)
            }
            return when (primitive.contentOrNull?.trim()?.lowercase()) {
                "true", "yes", "y", "1", "cached" -> DebridCacheHints(torBox = true, realDebrid = true)
                "false", "no", "n", "0", "uncached", "not cached" ->
                    DebridCacheHints(torBox = false, realDebrid = false)
                else -> DebridCacheHints()
            }
        }

        private fun fromObject(obj: JsonObject): DebridCacheHints {
            fun read(vararg keys: String): Boolean? {
                val primitive = keys.firstNotNullOfOrNull { key ->
                    obj[key] as? JsonPrimitive
                } ?: return null
                primitive.booleanOrNull?.let { return it }
                return when (primitive.contentOrNull?.trim()?.lowercase()) {
                    "true", "yes", "y", "1", "cached" -> true
                    "false", "no", "n", "0", "uncached", "not cached" -> false
                    else -> null
                }
            }
            return DebridCacheHints(
                torBox = read("torbox", "tor_box", "torBox"),
                realDebrid = read("realdebrid", "real_debrid", "real-debrid", "realDebrid"),
            )
        }
    }
}
