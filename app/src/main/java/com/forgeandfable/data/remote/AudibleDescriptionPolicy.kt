package com.forgeandfable.data.remote

import com.forgeandfable.domain.model.LibrarySynopsisPolicy

/**
 * Chooses book synopsis text for Audible catalog products.
 * Merchandising copy (cast lists, Dolby/Audible promos) must never fill the synopsis.
 */
object AudibleDescriptionPolicy {
    fun resolveCatalogDescription(
        publisherSummary: String?,
        merchandisingSummary: String?,
    ): String? {
        val publisher = publisherSummary?.trim()?.takeIf { it.isNotBlank() }
        if (publisher != null && !isMerchandisingCopy(publisher)) return publisher
        // Never fall back to merchandisingSummary — cast lists / Dolby promos are not synopses.
        return null
    }

    /** True when [text] looks like cast credits / store promo rather than a plot synopsis. */
    fun isMerchandisingCopy(text: String): Boolean {
        val normalized = text.trim()
        if (normalized.isEmpty()) return false
        val lower = normalized.lowercase()
        if (lower.startsWith("starring")) return true
        if ("available in dolby" in lower) return true
        if ("on audible" in lower && "available" in lower) return true
        // Dense cast credit lines: "Name as Character"
        val asRoleHits = Regex("""\bas\s+[A-ZÀ-ÖØ-Þ]""").findAll(normalized).count()
        if (asRoleHits >= 2) return true
        return false
    }

    fun displayableSynopsis(description: String): String? {
        val trimmed = description.trim()
        if (trimmed.isEmpty()) return null
        if (isMerchandisingCopy(trimmed)) return null
        if (LibrarySynopsisPolicy.isSourceMetadata(trimmed)) return null
        return trimmed
    }
}
