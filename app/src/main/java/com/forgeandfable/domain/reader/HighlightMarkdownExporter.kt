package com.forgeandfable.domain.reader

import com.forgeandfable.data.local.entity.HighlightEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Formats a book's highlights as Markdown: the book's title and author, then the
 * highlights grouped by chapter in reading order, each as a quote with its note
 * and date. Book text is escaped so a quote that happens to start with `#` or
 * contain `*` reads as the words the reader saw, not as formatting.
 */
object HighlightMarkdownExporter {
    fun export(
        title: String,
        author: String?,
        highlights: List<HighlightEntity>,
        chapterLabel: (HighlightEntity) -> String,
        exportedAt: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): String = buildString {
        appendLine("# ${escapeInline(oneLine(title).ifBlank { "Untitled" })}")
        author?.takeIf { it.isNotBlank() }?.let { appendLine("*by ${escapeInline(oneLine(it))}*") }
        appendLine()
        val count = if (highlights.size == 1) "1 highlight" else "${highlights.size} highlights"
        appendLine("$count · exported ${date(exportedAt, zone)} from Forge & Fable")

        val ordered = highlights.sortedWith(
            compareBy<HighlightEntity> { it.chapterIndex }
                .thenBy { it.pageNumber }
                .thenBy { EpubTextLocator.parse(it.locator)?.start ?: Int.MAX_VALUE }
                .thenBy { it.createdAt },
        )
        var currentHeading: String? = null
        ordered.forEach { highlight ->
            // EPUB chapter titles often carry line breaks ("CHAPTER II.\nThe Pool of Tears").
            val heading = oneLine(chapterLabel(highlight))
            if (heading != currentHeading) {
                appendLine()
                appendLine("## ${escapeInline(heading)}")
                currentHeading = heading
            }
            appendLine()
            quoteLines(highlight.selectedText).forEach { appendLine("> $it".trimEnd()) }
            val note = highlight.note.trim()
            if (note.isNotEmpty()) {
                appendLine()
                append("**Note:** ")
                appendLine(escapeBlock(note))
            }
            appendLine()
            appendLine("*Highlighted ${date(highlight.createdAt, zone)}*")
        }
    }

    /** File name for a saved export, without characters that file pickers reject. */
    fun fileName(title: String): String {
        val safe = title.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .take(80)
            .ifBlank { "Book" }
        return "$safe - highlights.md"
    }

    private fun quoteLines(text: String): List<String> =
        text.trim()
            .lines()
            .map { escapeLineStart(escapeInline(it.trim())) }
            // Collapse runs of blank lines so one stray gap does not end the quote early.
            .fold(mutableListOf<String>()) { acc, line ->
                if (line.isNotEmpty() || acc.lastOrNull()?.isNotEmpty() == true) acc += line
                acc
            }
            .dropLastWhile { it.isEmpty() }

    private fun oneLine(text: String): String = text.replace(Regex("""\s+"""), " ").trim()

    private fun escapeBlock(text: String): String =
        text.lines().joinToString("\n") { escapeLineStart(escapeInline(it.trim())) }

    internal fun escapeInline(text: String): String =
        text.replace(INLINE_SPECIALS) { "\\" + it.value }

    /** Escapes what only means something at the start of a line: headings, lists, quotes, rules. */
    private fun escapeLineStart(line: String): String = when {
        line.startsWith("#") || line.startsWith("+") || line.startsWith("-") || line.startsWith("=") ->
            "\\" + line
        else -> ORDERED_LIST.replace(line) { "${it.groupValues[1]}\\${it.groupValues[2]}${it.groupValues[3]}" }
    }

    private fun date(epochMillis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()

    private val INLINE_SPECIALS = Regex("""[\\`*_\[\]<>|~]""")
    private val ORDERED_LIST = Regex("""^(\d+)([.)])(\s|$)""")
}
