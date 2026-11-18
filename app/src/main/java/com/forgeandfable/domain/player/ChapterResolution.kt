package com.forgeandfable.domain.player

/** Where the chapter list shown for a book came from. */
enum class ChapterOrigin {
    /** Stored in the library database for this item. */
    PERSISTED,

    /** Provider metadata with real start offsets, such as Audnexus chapters for an ASIN. */
    PROVIDER,

    /** Read out of the audio container: ID3 `CHAP`/`CTOC` frames or MP4 `chpl` atoms. */
    CONTAINER,

    /** Nothing had chapters, so the book is presented as one whole-book chapter. */
    WHOLE_BOOK,
}

/** A chapter list together with the source it was resolved from. */
data class ResolvedChapters(
    val chapters: List<PlayerChapter>,
    val origin: ChapterOrigin,
)

/**
 * Decides which chapter list a book plays with.
 *
 * A downloaded file can be read before playback, so `ChapterRepository.buildBookChapters`
 * reads its own chapters out of the container. A stream cannot: the bytes are only
 * fetched as they play, and a remote MP4 gives Media3 no chapter frames at all. So a
 * streamed book resolves its chapters from the provider metadata the detail and library
 * screens already fetch, falls back to whatever the container reports while it plays,
 * and finally to one whole-book chapter — never an empty list with dead skip buttons.
 */
object ChapterResolutionPolicy {

    /** Title of the single chapter a book without any chapter data is presented as. */
    const val WHOLE_BOOK_TITLE = "Whole book"

    /**
     * Provider offsets only line up with this book when its first chapter starts at the
     * beginning of the file. A larger first offset means the offsets are relative to some
     * other edition's timeline, so they are not usable as positions.
     */
    private const val PROVIDER_START_TOLERANCE_MS = 15_000L

    /**
     * Resolves the chapter list in order of trust: what the library already stored, then
     * provider metadata, then the container, then one whole-book chapter.
     *
     * @param persisted Chapters already stored for this item.
     * @param provider Provider-supplied chapters carrying real start offsets.
     * @param container Chapters read out of the audio container during this session.
     * @param bookDurationMs Known duration of the whole book; 0 while a stream has not
     *  reported its duration yet, which is why the whole-book fallback waits for it.
     * @param bookTimelineKnown False for a multi-file book whose per-part durations are
     *  unknown, where no book-wide offset can be mapped onto a file yet.
     */
    fun resolve(
        persisted: List<PlayerChapter>,
        provider: List<PlayerChapter>,
        container: List<PlayerChapter>,
        bookDurationMs: Long,
        bookTimelineKnown: Boolean = true,
    ): ResolvedChapters {
        // Without per-part durations, a book-wide offset cannot be turned into a file and
        // an offset inside it: seeking to a chapter, and reporting which one is playing,
        // would both work in the current file only. Better to publish no chapters than a
        // list the player cannot navigate, so multipart streams keep the controls disabled
        // until a real book-wide timeline exists.
        if (!bookTimelineKnown) return ResolvedChapters(emptyList(), ChapterOrigin.WHOLE_BOOK)
        if (persisted.isNotEmpty()) {
            return ResolvedChapters(persisted.sortedBy { it.startMs }, ChapterOrigin.PERSISTED)
        }
        usableProviderChapters(provider)?.let { return ResolvedChapters(it, ChapterOrigin.PROVIDER) }
        if (container.isNotEmpty()) {
            return ResolvedChapters(
                container.filter { it.startMs >= 0L }.sortedBy { it.startMs },
                ChapterOrigin.CONTAINER,
            )
        }
        if (bookDurationMs > 0L) {
            return ResolvedChapters(listOf(wholeBookChapter(bookDurationMs)), ChapterOrigin.WHOLE_BOOK)
        }
        return ResolvedChapters(emptyList(), ChapterOrigin.WHOLE_BOOK)
    }

    /**
     * Provider chapters usable as a chapter timeline, or null when they are not: fewer
     * than two chapters, an offset before the start, a first chapter far past the start
     * of the file, or nothing to display a title from.
     */
    private fun usableProviderChapters(provider: List<PlayerChapter>): List<PlayerChapter>? {
        val usable = provider
            .map { it.copy(title = it.title.trim()) }
            .filter { it.title.isNotBlank() && it.startMs >= 0L }
            .sortedBy { it.startMs }
            .distinctBy { it.startMs }
        if (usable.size < 2) return null
        if (usable.first().startMs > PROVIDER_START_TOLERANCE_MS) return null
        return usable.mapIndexed { index, chapter ->
            chapter.copy(
                endMs = chapter.endMs ?: usable.getOrNull(index + 1)?.startMs,
            )
        }
    }

    private fun wholeBookChapter(durationMs: Long): PlayerChapter = PlayerChapter(
        title = WHOLE_BOOK_TITLE,
        startMs = 0L,
        endMs = durationMs,
    )
}
