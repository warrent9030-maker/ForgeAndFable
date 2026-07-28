package com.forgeandfable.ui.screens.search

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Pure policy for validating, ordering, and serializing search history. */
object SearchHistoryPolicy {
    const val MAX_ENTRIES = 10
    private const val MIN_QUERY_LENGTH = 2

    fun normalize(query: String): String = query.trim().replace(Regex("\\s+"), " ")

    fun isMeaningful(query: String): Boolean = normalize(query).length >= MIN_QUERY_LENGTH

    fun add(history: List<String>, query: String, limit: Int = MAX_ENTRIES): List<String> {
        val normalized = normalize(query)
        if (!isMeaningful(normalized) || limit <= 0) return sanitize(history, limit)

        return listOf(normalized)
            .plus(history.filterNot { normalize(it).equals(normalized, ignoreCase = true) })
            .let { sanitize(it, limit) }
    }

    fun remove(history: List<String>, query: String, limit: Int = MAX_ENTRIES): List<String> {
        val normalized = normalize(query)
        return sanitize(
            history.filterNot { normalize(it).equals(normalized, ignoreCase = true) },
            limit,
        )
    }

    fun clear(): List<String> = emptyList()

    fun sanitize(history: List<String>, limit: Int = MAX_ENTRIES): List<String> {
        if (limit <= 0) return emptyList()
        val seen = mutableSetOf<String>()
        return history.asSequence()
            .map(::normalize)
            .filter(::isMeaningful)
            .filter { seen.add(it.lowercase(Locale.ROOT)) }
            .take(limit)
            .toList()
    }

    fun encode(history: List<String>): String = JsonArray(
        sanitize(history).map(::JsonPrimitive)
    ).toString()

    fun decode(stored: String?): List<String> {
        if (stored.isNullOrBlank()) return emptyList()
        return try {
            val array = Json.parseToJsonElement(stored) as? JsonArray ?: return emptyList()
            sanitize(array.mapNotNull { (it as? JsonPrimitive)?.contentOrNull })
        } catch (_: SerializationException) {
            emptyList()
        } catch (_: IllegalArgumentException) {
            emptyList()
        }
    }
}

@Singleton
class SearchHistoryStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val preferences: SharedPreferences = context.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )
    private val _history = MutableStateFlow(readHistory())
    val history: StateFlow<List<String>> = _history.asStateFlow()

    @Synchronized
    fun add(query: String) {
        update(SearchHistoryPolicy.add(_history.value, query))
    }

    @Synchronized
    fun remove(query: String) {
        update(SearchHistoryPolicy.remove(_history.value, query))
    }

    @Synchronized
    fun clear() {
        update(emptyList())
    }

    private fun readHistory(): List<String> {
        val stored = try {
            preferences.getString(KEY_HISTORY, null)
        } catch (_: ClassCastException) {
            null
        }
        val decoded = SearchHistoryPolicy.decode(stored)
        if (stored != null && decoded.isEmpty() && stored != "[]") {
            preferences.edit().remove(KEY_HISTORY).apply()
        }
        return decoded
    }

    private fun update(history: List<String>) {
        val sanitized = SearchHistoryPolicy.sanitize(history)
        _history.value = sanitized
        preferences.edit().putString(KEY_HISTORY, SearchHistoryPolicy.encode(sanitized)).apply()
    }

    private companion object {
        const val PREFERENCES_NAME = "search_history"
        const val KEY_HISTORY = "queries"
    }
}
