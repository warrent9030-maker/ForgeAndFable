package com.forgeandfable.domain.metadata

/**
 * Parsing, normalisation, and display for a book's publication date.
 *
 * Providers disagree about how much of a date they know: Audible returns a full
 * day, Google Books often a year and month, Open Library frequently just a year.
 * Rather than pad the unknown parts with an invented January 1st — which then
 * reads back as a real, wrong date — a release date is stored at whatever
 * precision was actually supplied, as a partial ISO-8601 string:
 *
 * - `YYYY`
 * - `YYYY-MM`
 * - `YYYY-MM-DD`
 *
 * [parse] is deliberately generous about input so a hand-typed `03/2019` or a
 * provider's `2019-03-14T00:00:00Z` both land on the same stored value, while
 * [normalize] is strict about output so everything downstream can assume one of
 * the three shapes above.
 */
object ReleaseDateFormat {

    /**
     * Publication dates predating this are almost always a parsing accident
     * (a page count or an id read as a year) rather than a genuinely ancient
     * printing, and a four-digit year is the only shape we accept anyway.
     */
    private const val MIN_YEAR = 1000
    private const val MAX_YEAR = 2999

    private val ISO = Regex("""^(\d{4})(?:-(\d{1,2}))?(?:-(\d{1,2}))?""")
    private val SLASHED = Regex("""^(\d{1,2})/(\d{1,2})/(\d{4})$""")
    private val MONTH_YEAR = Regex("""^(\d{1,2})/(\d{4})$""")

    private val MONTH_NAMES = listOf(
        "january", "february", "march", "april", "may", "june",
        "july", "august", "september", "october", "november", "december",
    )

    /** Human-readable month names, indexed by the 1-based month number. */
    private fun monthName(month: Int): String =
        MONTH_NAMES[month - 1].replaceFirstChar(Char::uppercase)

    /**
     * Best-effort read of anything a provider or a person might supply.
     *
     * Returns a normalised partial ISO string, or null when [raw] carries no
     * recoverable date. Never throws — an unparseable value is simply unknown.
     */
    fun parse(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null

        // "14 March 2019", "March 2019", "Mar 14, 2019" — pull the month by name
        // before falling through to the numeric forms, because a spelled-out
        // month is unambiguous where 03/04 is not.
        namedMonth(text)?.let { return it }

        SLASHED.matchEntire(text)?.let { match ->
            // Ambiguous by nature. The app ships en-GB copy and most providers
            // that emit slashes here are European, so day-first it is; a value
            // that cannot be a day-first date is retried month-first below.
            val (first, second, year) = match.destructured
            // Strict on both attempts: a lenient first attempt would answer
            // "2019" for 03/14/2019 rather than letting the month-first reading
            // recover the full date.
            strictDate(year.toInt(), second.toInt(), first.toInt())
                ?.let { return it }
            strictDate(year.toInt(), first.toInt(), second.toInt())
                ?.let { return it }
            return null
        }

        MONTH_YEAR.matchEntire(text)?.let { match ->
            val (month, year) = match.destructured
            return dateOrNull(year.toInt(), month.toInt(), null)
        }

        ISO.find(text)?.let { match ->
            val year = match.groupValues[1].toInt()
            val month = match.groupValues[2].takeIf(String::isNotEmpty)?.toInt()
            val day = match.groupValues[3].takeIf(String::isNotEmpty)?.toInt()
            return dateOrNull(year, month, day)
        }

        // A bare year embedded in prose ("First published 1979").
        Regex("""\b(\d{4})\b""").find(text)?.let { match ->
            return dateOrNull(match.groupValues[1].toInt(), null, null)
        }

        return null
    }

    /**
     * Strict validation of an already-canonical value, for the editor's save
     * path: returns the value unchanged when it is one of the three accepted
     * shapes and describes a real calendar date, and null otherwise.
     */
    fun normalize(value: String?): String? {
        val text = value?.trim().orEmpty()
        if (text.isEmpty()) return null
        val match = Regex("""^(\d{4})(?:-(\d{2})(?:-(\d{2}))?)?$""").matchEntire(text)
            ?: return null
        val year = match.groupValues[1].toInt()
        val month = match.groupValues[2].takeIf(String::isNotEmpty)?.toInt()
        val day = match.groupValues[3].takeIf(String::isNotEmpty)?.toInt()
        return strictDate(year, month, day)
    }

    /**
     * Renders a stored value for display, degrading with its precision:
     * `2019-03-14` → "14 March 2019", `2019-03` → "March 2019", `2019` → "2019".
     * Returns null when there is nothing worth showing.
     */
    fun display(value: String?): String? {
        val normalized = normalize(value) ?: return null
        val parts = normalized.split('-')
        val year = parts[0]
        val month = parts.getOrNull(1)?.toInt() ?: return year
        val day = parts.getOrNull(2)?.toInt() ?: return "${monthName(month)} $year"
        return "$day ${monthName(month)} $year"
    }

    /** The publication year alone, for grouping and sorting. */
    fun year(value: String?): Int? = normalize(value)?.take(4)?.toIntOrNull()

    private fun namedMonth(text: String): String? {
        val lower = text.lowercase()
        // Match whole words that are a prefix of a month name, which accepts
        // "march", "mar", "sept", and "sep" alike without a table of every
        // abbreviation. Requiring three letters keeps stray short words out, and
        // requiring a whole word keeps "march" inside "marching" out.
        val monthIndex = Regex("""[a-z]+""").findAll(lower)
            .map(MatchResult::value)
            .filter { it.length >= 3 }
            .firstNotNullOfOrNull { word ->
                MONTH_NAMES.indexOfFirst { it.startsWith(word) }.takeIf { it >= 0 }
            }
            ?: return null
        val year = Regex("""\b(\d{4})\b""").find(lower)?.groupValues?.get(1)?.toInt()
            ?: return null
        val day = Regex("""\b(\d{1,2})\b""").find(lower)?.groupValues?.get(1)?.toInt()
        return dateOrNull(year, monthIndex + 1, day)
    }

    /**
     * Builds a normalised string from parts, dropping to a coarser precision
     * rather than failing when only the finer part is out of range: a bad day
     * still leaves a usable year and month. Returns null when the year itself is
     * implausible. Used when reading messy input, where salvaging what is legible
     * beats discarding the whole value.
     */
    private fun dateOrNull(year: Int, month: Int?, day: Int?): String? {
        if (year !in MIN_YEAR..MAX_YEAR) return null
        if (month == null || month !in 1..12) return year.toString()
        val padded = "%04d-%02d".format(year, month)
        if (day == null || day !in 1..daysInMonth(year, month)) return padded
        return "%s-%02d".format(padded, day)
    }

    /**
     * As [dateOrNull], but a part that was supplied and is out of range fails the
     * whole value instead of being dropped. Used where a degraded answer would be
     * indistinguishable from a correct one — validating an already-canonical
     * value, and choosing between two readings of an ambiguous slashed date.
     */
    private fun strictDate(year: Int, month: Int?, day: Int?): String? {
        if (month != null && month !in 1..12) return null
        if (day != null && (month == null || day !in 1..daysInMonth(year, month))) return null
        return dateOrNull(year, month, day)
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        1, 3, 5, 7, 8, 10, 12 -> 31
        4, 6, 9, 11 -> 30
        else -> if (isLeapYear(year)) 29 else 28
    }

    private fun isLeapYear(year: Int): Boolean =
        year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)
}
