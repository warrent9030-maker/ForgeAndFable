package com.forgeandfable.domain.export

/**
 * UI-facing snapshot of a bulk Kindle export job.
 */
data class KindleExportStatus(
    val jobId: String,
    val totalBooks: Int,
    val processedCount: Int,
    val state: State,
    val failures: List<BookFailure> = emptyList(),
    val whitelistWarning: Boolean = false,
) {
    enum class State {
        QUEUED,
        PREPARING,
        SENDING,
        /** The email is ready to open from a notification; delivery is unconfirmed. */
        DONE,
        FAILED,
    }

    data class BookFailure(
        val bookId: Long,
        val title: String,
        val reason: String,
    )

    val isComplete: Boolean
        get() = state == State.DONE || state == State.FAILED

    val successCount: Int
        get() = processedCount - failures.size

    /** A terminal partial export can have attachments; a job-level failure cannot. */
    val readyCount: Int
        get() = when {
            state == State.DONE -> successCount
            state == State.FAILED && failures.isNotEmpty() && failures.all { it.bookId > 0 } -> successCount
            else -> 0
        }.coerceAtLeast(0)
}
