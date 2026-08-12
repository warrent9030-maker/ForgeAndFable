package com.forgeandfable.domain.model

/**
 * Keeps torrent/source metadata out of the library synopsis field.
 *
 * Scrapers stash seeder counts and posted dates in [LibraryItemEntity.description]
 * for source ranking. That text must not replace a book's plot synopsis.
 */
object LibrarySynopsisPolicy {
    private val seedersPattern = Regex("""\d+\s+seeders?""", RegexOption.IGNORE_CASE)
    private val postedDatePattern = Regex("""posted\s+\d{4}-\d{2}-\d{2}""", RegexOption.IGNORE_CASE)

    fun isSourceMetadata(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        return seedersPattern.containsMatchIn(trimmed) || postedDatePattern.containsMatchIn(trimmed)
    }

    fun needsEnrichment(description: String): Boolean {
        val trimmed = description.trim()
        return trimmed.isEmpty() || isSourceMetadata(trimmed)
    }

    fun preferForLibrary(existing: String?, incoming: String): String {
        val existingTrimmed = existing?.trim().orEmpty()
        val incomingTrimmed = incoming.trim()
        if (existingTrimmed.isNotEmpty() && !isSourceMetadata(existingTrimmed)) return existingTrimmed
        if (incomingTrimmed.isNotEmpty() && !isSourceMetadata(incomingTrimmed)) return incomingTrimmed
        return if (isSourceMetadata(existingTrimmed)) "" else existingTrimmed
    }
}
