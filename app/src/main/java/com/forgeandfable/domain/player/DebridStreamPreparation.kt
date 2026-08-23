package com.forgeandfable.domain.player

import com.forgeandfable.data.local.entity.LibraryItemEntity

/**
 * The outcome of preparing a magnet for debrid streaming.
 *
 * Replaces a nullable return whose ten separate `null` paths all reached the
 * user as the same "still preparing, tap Stream again" advice — including the
 * cases where the provider had explicitly reported failure and retrying could
 * never work.
 */
sealed interface DebridStreamPreparation {

    /** Files are ready; [item] carries the resolved provider file ids. */
    data class Ready(val item: LibraryItemEntity) : DebridStreamPreparation

    /**
     * The provider is still caching the torrent, and a worker is now carrying
     * that wait in the background. Retrying does not help and is not offered;
     * the user is told it will continue without them.
     */
    data class PreparingInBackground(
        val item: LibraryItemEntity,
        val provider: DebridCacheProvider,
        val startedAt: Long,
    ) : DebridStreamPreparation

    /** The provider reported the torrent itself failed. Retrying cannot succeed. */
    data class ProviderFailed(val reason: String?) : DebridStreamPreparation

    /** The torrent resolved, but holds nothing this app can play. */
    data class NoPlayableFiles(val detail: String? = null) : DebridStreamPreparation

    /**
     * Several playable audio files and no way to pick between them
     * automatically; [files] is handed to the same picker the download path
     * uses.
     */
    data class NeedsFileChoice(
        val item: LibraryItemEntity,
        val torrentId: String,
        val provider: DebridCacheProvider,
    ) : DebridStreamPreparation

    /** No debrid provider is enabled, or its token is missing. */
    data object NotConfigured : DebridStreamPreparation

    /** The provider rejected the magnet. [message] is the redacted provider error. */
    data class SubmissionFailed(val message: String) : DebridStreamPreparation

    /** Not a magnet, so there is no debrid stream to prepare. */
    data object NotStreamable : DebridStreamPreparation
}

/**
 * One distinct, actionable message per outcome, and a retry offered only where
 * retrying can actually work.
 */
object DebridStreamPreparationMessages {
    fun message(preparation: DebridStreamPreparation, elapsedMillis: Long? = null): String =
        when (preparation) {
            is DebridStreamPreparation.Ready ->
                "Ready to play."
            is DebridStreamPreparation.PreparingInBackground -> {
                val provider = preparation.provider.displayName
                "$provider is still downloading this torrent${elapsedSuffix(elapsedMillis)}. " +
                    "It will keep going in the background — you can leave this screen, " +
                    "and it will be ready to play when it finishes."
            }
            is DebridStreamPreparation.ProviderFailed ->
                preparation.reason?.takeIf { it.isNotBlank() }
                    ?.let { "This torrent failed on the provider: $it. Try another version." }
                    ?: "This torrent failed on the provider and cannot be played. Try another version."
            is DebridStreamPreparation.NoPlayableFiles ->
                preparation.detail?.takeIf { it.isNotBlank() }
                    ?: "This release has no audio this app can play. Try another version."
            is DebridStreamPreparation.NeedsFileChoice ->
                "This release has several audiobook files. Choose which one to play."
            DebridStreamPreparation.NotConfigured ->
                TORRENT_SOURCE_NEEDS_DOWNLOAD
            is DebridStreamPreparation.SubmissionFailed ->
                preparation.message
            DebridStreamPreparation.NotStreamable ->
                "This source cannot be streamed. Use Add & Download instead."
        }

    /**
     * Retry is offered only where the same tap could plausibly succeed. A dead
     * torrent, a release with no playable audio, and a preparation already
     * continuing in the background are all cases where a Retry button is a lie.
     */
    fun allowsRetry(preparation: DebridStreamPreparation): Boolean =
        when (preparation) {
            is DebridStreamPreparation.SubmissionFailed -> true
            DebridStreamPreparation.NotConfigured -> true
            is DebridStreamPreparation.Ready,
            is DebridStreamPreparation.PreparingInBackground,
            is DebridStreamPreparation.ProviderFailed,
            is DebridStreamPreparation.NoPlayableFiles,
            is DebridStreamPreparation.NeedsFileChoice,
            DebridStreamPreparation.NotStreamable,
            -> false
        }

    private fun elapsedSuffix(elapsedMillis: Long?): String {
        val minutes = elapsedMillis?.takeIf { it > 0L }?.div(60_000L) ?: return ""
        return when {
            minutes < 1L -> ""
            minutes == 1L -> " (1 minute so far)"
            else -> " ($minutes minutes so far)"
        }
    }
}

val DebridCacheProvider.displayName: String
    get() = when (this) {
        DebridCacheProvider.TORBOX -> "TorBox"
        DebridCacheProvider.REAL_DEBRID -> "Real-Debrid"
    }
