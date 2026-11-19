package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.domain.model.MediaType

/** The book Play on headphones or the system media card picks up again, and where. */
internal data class ResumptionTarget(
    val item: LibraryItemEntity,
    val positionMs: Long,
    /** 0..1, for the media card's "percent complete". */
    val progress: Double,
)

/**
 * Which book to resume when Forge & Fable isn't running (idea-2026-10-29-2):
 * the audiobook played most recently, at its saved position. A finished one
 * isn't restarted; the Up next pick takes its place if there is one, and
 * otherwise nothing resumes. Ebooks, including read-aloud, are ignored.
 */
internal object PlaybackResumptionPolicy {
    fun choose(
        lastAudiobook: Pair<ProgressEntity, LibraryItemEntity>?,
        pick: LibraryItemEntity?,
        pickProgress: ProgressEntity?,
    ): ResumptionTarget? {
        val (progress, item) = lastAudiobook ?: return null
        if (!progress.isCompleted) return ResumptionTarget(item, progress.positionMs.coerceAtLeast(0L), progress.progress)
        val next = pick
            ?.takeIf { it.mediaType == MediaType.AUDIOBOOK && it.id != item.id }
            ?.takeIf { pickProgress?.isCompleted != true }
            ?: return null
        return ResumptionTarget(next, pickProgress?.positionMs?.coerceAtLeast(0L) ?: 0L, pickProgress?.progress ?: 0.0)
    }
}

/**
 * Finds the book to resume and loads it, paused, through the normal player
 * path so per-book speed, boost and chapters apply. Media3 then plays it for a
 * media-button Play, or shows it on the system's resume card at boot.
 */
internal class PlaybackResumptionController(
    /** Saved progress, any order. */
    private val allProgress: suspend () -> List<ProgressEntity>,
    private val getItem: suspend (Long) -> LibraryItemEntity?,
    private val getProgress: suspend (Long) -> ProgressEntity?,
    private val upNextPickId: () -> Long?,
    /** The library item the player holds now, if any. */
    private val loadedItemId: () -> Long?,
    private val prepare: suspend (LibraryItemEntity) -> AudiobookPreparationResult,
    private val load: suspend (AudiobookPlaybackPreparation, positionMs: Long) -> Unit,
    /** The Up next pick was started, as UpNextController.startNext does; it is used up. */
    private val clearPick: () -> Unit = {},
) {
    suspend fun target(): ResumptionTarget? {
        val lastAudiobook = allProgress()
            .sortedByDescending { it.lastUpdatedAt }
            .asSequence()
            .firstNotNullOfOrNull { progress ->
                // Fetched one at a time: the newest audiobook is usually first.
                getItem(progress.libraryItemId)?.takeIf { it.mediaType == MediaType.AUDIOBOOK }?.let { progress to it }
            }
        val pick = upNextPickId()?.let { getItem(it) }
        return PlaybackResumptionPolicy.choose(lastAudiobook, pick, pick?.let { getProgress(it.id) })
    }

    /** The target, loaded and paused; null when there is nothing to resume or it can't be prepared. */
    suspend fun loadTarget(): ResumptionTarget? {
        val target = target() ?: return null
        if (loadedItemId() == target.item.id) return target
        val prepared = prepare(target.item) as? AudiobookPreparationResult.Ready ?: return null
        load(prepared.preparation, target.positionMs)
        if (upNextPickId() == target.item.id) clearPick()
        return target
    }
}
