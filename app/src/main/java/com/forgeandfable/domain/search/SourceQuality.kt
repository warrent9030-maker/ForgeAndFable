package com.forgeandfable.domain.search

/**
 * Provider-supplied quality for a source search hit. Absent unless the scraper
 * mapping actually produced a score or tier — the app does not invent one.
 */
data class SourceQuality(
    val score: Int? = null,
    val tier: String? = null,
) {
    fun displayLabel(): String? {
        val tierText = tier?.takeIf { it.isNotBlank() }
        val scoreText = score?.toString()
        return when {
            tierText != null && scoreText != null -> "$tierText · $scoreText"
            tierText != null -> tierText
            scoreText != null -> "Score $scoreText"
            else -> null
        }
    }

    /**
     * Small ranking adjustment so quality can break ties among title matches
     * without outranking an exact title/author hit.
     */
    fun rankingBoost(): Int {
        val fromScore = score?.let { (it.coerceIn(0, 100) * 20) / 100 } ?: 0
        return if (score != null) {
            fromScore + when (tierKind()) {
                TierKind.HIGH -> 2
                TierKind.LOW -> -4
                else -> 0
            }
        } else {
            when (tierKind()) {
                TierKind.HIGH -> 8
                TierKind.STANDARD -> 4
                TierKind.LOW -> -6
                TierKind.UNKNOWN -> 0
            }
        }
    }

    fun compareKey(): Int {
        val scorePart = score ?: -1
        val tierPart = when (tierKind()) {
            TierKind.HIGH -> 3
            TierKind.STANDARD -> 2
            TierKind.UNKNOWN -> if (score != null) 1 else 0
            TierKind.LOW -> 0
        }
        return scorePart * 10 + tierPart
    }

    private fun tierKind(): TierKind {
        val normalized = BookSearchRanking.normalize(tier.orEmpty())
        if (normalized.isBlank()) return TierKind.UNKNOWN
        return when {
            HIGH_TIERS.any { normalized.contains(it) } -> TierKind.HIGH
            LOW_TIERS.any { normalized.contains(it) } -> TierKind.LOW
            STANDARD_TIERS.any { normalized.contains(it) } -> TierKind.STANDARD
            else -> TierKind.UNKNOWN
        }
    }

    private enum class TierKind { HIGH, STANDARD, LOW, UNKNOWN }

    companion object {
        fun parse(scoreRaw: String?, tierRaw: String?): SourceQuality? {
            val score = parseScore(scoreRaw)
            val tier = parseTier(tierRaw)
            if (score == null && tier == null) return null
            return SourceQuality(score = score, tier = tier)
        }

        fun compare(a: SourceQuality?, b: SourceQuality?): Int {
            val aKey = a?.compareKey() ?: Int.MIN_VALUE
            val bKey = b?.compareKey() ?: Int.MIN_VALUE
            return aKey.compareTo(bKey)
        }

        private fun parseScore(raw: String?): Int? {
            val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
            PERCENT.matchEntire(text)?.let { match ->
                return match.groupValues[1].toDouble().toInt().takeIf { it in 0..100 }
            }
            FRACTION.matchEntire(text)?.let { match ->
                val numerator = match.groupValues[1].toDouble()
                val denominator = match.groupValues[2].toDouble()
                if (denominator <= 0.0) return null
                return ((numerator / denominator) * 100.0).toInt().coerceIn(0, 100)
            }
            val number = text.toDoubleOrNull() ?: return null
            return when {
                number in 0.0..10.0 && text.contains('.') ->
                    (number * 10.0).toInt().coerceIn(0, 100)
                number in 0.0..100.0 -> number.toInt()
                else -> null
            }
        }

        private fun parseTier(raw: String?): String? {
            val text = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
            if (text.length > MAX_TIER_LENGTH) return null
            if (text.contains("://") || text.startsWith("www.", ignoreCase = true)) return null
            if (parseScore(text) != null && !text.any { it.isLetter() }) return null
            return text
        }

        private val PERCENT = Regex("""^(\d+(?:\.\d+)?)\s*%$""")
        private val FRACTION = Regex("""^(\d+(?:\.\d+)?)\s*/\s*(\d+(?:\.\d+)?)$""")
        private const val MAX_TIER_LENGTH = 32

        private val HIGH_TIERS = listOf(
            "hq", "high", "web dl", "webdl", "bluray", "blu ray", "remux",
            "lossless", "flac", "premium",
        )
        private val STANDARD_TIERS = listOf("standard", "std", "good", "webrip")
        private val LOW_TIERS = listOf("cam", "telesync", "screener", "lq", "low", "poor", "satrip")
    }
}
