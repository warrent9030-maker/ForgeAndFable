package com.forgeandfable.domain.player

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Shown in the player and the notification while the next book is about to start. */
data class UpNextCountdown(
    val itemId: Long,
    val title: String,
    val secondsLeft: Int,
)

/** A book finished playing; [suppressed] when a sleep timer had already called time. */
data class BookEnded(
    val itemId: Long,
    val suppressed: Boolean,
)

object UpNextPolicy {
    const val COUNTDOWN_SECONDS = 5

    /**
     * The book to continue with after [current]: the explicit pick when there
     * is one, otherwise (with [continueSeries]) the unfinished library
     * audiobook in the same series with the lowest number above [current]'s.
     */
    fun nextBook(
        current: LibraryItemEntity,
        library: List<LibraryItemEntity>,
        explicitPickId: Long?,
        continueSeries: Boolean,
    ): LibraryItemEntity? {
        explicitPickId
            ?.takeIf { it != current.id }
            ?.let { id -> library.firstOrNull { it.id == id && it.mediaType == MediaType.AUDIOBOOK } }
            ?.let { return it }
        if (!continueSeries) return null
        val series = normalizeSeries(current.seriesName)
        val number = current.seriesNumber
        if (series.isEmpty() || number == null) return null
        return library
            .filter { candidate ->
                candidate.id != current.id &&
                    candidate.mediaType == MediaType.AUDIOBOOK &&
                    !candidate.isFinished &&
                    normalizeSeries(candidate.seriesName) == series &&
                    (candidate.seriesNumber ?: return@filter false) > number
            }
            .minByOrNull { it.seriesNumber ?: Double.MAX_VALUE }
    }

    fun normalizeSeries(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    /**
     * A sleep timer that ran out at or before the end of the book wins: an
     * end-of-chapter timer is due at the last chapter's end, and a timed one
     * that is fading or at zero has already called time.
     */
    fun suppressedBySleepTimer(state: PlaybackState): Boolean =
        state.sleepTimerIsEndOfChapter ||
            state.sleepTimerIsFading ||
            state.sleepTimerRemainingMs?.let { it <= 0L } == true
}

class UpNextPreferences internal constructor(private val preferences: SharedPreferences) {
    @Inject constructor(@ApplicationContext context: Context) :
        this(context.getSharedPreferences(FILE, Context.MODE_PRIVATE))

    /**
     * On by default: a series is usually listened to in order, the countdown
     * can be cancelled, and a sleep timer still stops playback.
     */
    var continueSeries: Boolean
        get() = preferences.getBoolean(KEY_CONTINUE_SERIES, true)
        set(value) = preferences.edit { putBoolean(KEY_CONTINUE_SERIES, value) }

    /** The book the user chose with "Play next"; used once, then cleared. */
    var explicitNextId: Long?
        get() = preferences.getLong(KEY_EXPLICIT_NEXT, NONE).takeIf { it > 0L }
        set(value) = preferences.edit {
            if (value == null || value <= 0L) remove(KEY_EXPLICIT_NEXT) else putLong(KEY_EXPLICIT_NEXT, value)
        }

    companion object {
        const val FILE = "up_next"
        const val KEY_CONTINUE_SERIES = "continue_series"
        const val KEY_EXPLICIT_NEXT = "explicit_next_id"
        private const val NONE = -1L
    }
}

/**
 * Moves on to the next book when one ends: a short cancellable countdown,
 * then the normal [AudiobookPlaybackCoordinator] path, so delivery
 * preferences, per-book overrides and the saved position all apply.
 */
@Singleton
class UpNextController @Inject constructor(
    private val playerManager: ForgePlayerManager,
    private val libraryRepository: LibraryRepository,
    private val coordinator: AudiobookPlaybackCoordinator,
    private val preferences: UpNextPreferences,
) {
    private var countdownJob: Job? = null
    private lateinit var scope: CoroutineScope
    private val _movingOn = MutableStateFlow(false)

    /**
     * True from a book's end until the next book has started, or until it's
     * clear none will. [PlaybackService] stays in the foreground meanwhile:
     * from the background, Android won't let it back in to play the next
     * book (WAR-57).
     */
    val movingOn: StateFlow<Boolean> = _movingOn.asStateFlow()

    fun start(scope: CoroutineScope) {
        this.scope = scope
        scope.launch {
            playerManager.bookEnded.collect { ended -> onBookEnded(ended) }
        }
    }

    fun cancel() {
        countdownJob?.cancel()
        countdownJob = null
        playerManager.setUpNext(null)
        _movingOn.value = false
    }

    /** Skips the rest of the countdown. */
    fun playNow() {
        val countdown = playerManager.playbackState.value.upNext ?: return
        countdownJob?.cancel()
        countdownJob = launchMove { startNext(countdown.itemId) }
    }

    private fun onBookEnded(ended: BookEnded) {
        cancel()
        if (ended.suppressed) return
        countdownJob = launchMove move@{
            val current = libraryRepository.getById(ended.itemId) ?: return@move
            val next = UpNextPolicy.nextBook(
                current = current,
                library = libraryRepository.getAllItems(),
                explicitPickId = preferences.explicitNextId,
                continueSeries = preferences.continueSeries,
            ) ?: return@move
            for (seconds in UpNextPolicy.COUNTDOWN_SECONDS downTo 1) {
                playerManager.setUpNext(UpNextCountdown(next.id, next.title, seconds))
                // Anything the user does with the player in the meantime, such
                // as replaying or opening another book, cancels the move.
                val interrupted = withTimeoutOrNull(1_000L) {
                    playerManager.playbackState.first {
                        it.libraryItemId != ended.itemId || it.isPlaying
                    }
                } != null
                if (interrupted) {
                    playerManager.setUpNext(null)
                    return@move
                }
            }
            startNext(next.id)
        }
    }

    /** Runs [block] as the current move, with [movingOn] set from now until it ends. */
    private fun launchMove(block: suspend () -> Unit): Job {
        _movingOn.value = true
        lateinit var job: Job
        job = scope.launch {
            try {
                block()
            } finally {
                // A move replaced by a newer one leaves the flag to it.
                if (countdownJob === job) _movingOn.value = false
            }
        }
        return job
    }

    private suspend fun startNext(itemId: Long) {
        playerManager.setUpNext(null)
        val next = libraryRepository.getById(itemId) ?: return
        if (preferences.explicitNextId == itemId) preferences.explicitNextId = null
        val result = runCatching { coordinator.playDefault(next) }.getOrNull()
        if (result != AudiobookPlaybackResult.Started) {
            // One attempt only: a book that can't start now is reported, not retried.
            val reason = when (result) {
                is AudiobookPlaybackResult.DownloadRequired -> "Download it first to play it."
                is AudiobookPlaybackResult.Failed -> result.reason.toUserMessage()
                else -> "It could not be started."
            }
            playerManager.reportUpNextFailure("Couldn't start ${next.title}. $reason")
        }
    }
}
