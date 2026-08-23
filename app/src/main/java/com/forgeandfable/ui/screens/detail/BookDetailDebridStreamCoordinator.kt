package com.forgeandfable.ui.screens.detail

import android.content.Context
import androidx.work.WorkManager
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.remote.auth.DebridProviderKey
import com.forgeandfable.data.remote.auth.TokenProvider
import com.forgeandfable.data.repository.AudibleRepository
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.data.repository.RealDebridRepository
import com.forgeandfable.data.repository.TorBoxRepository
import com.forgeandfable.data.repository.TorBoxSourceType
import com.forgeandfable.domain.download.DebridDownloadRetryWorker
import com.forgeandfable.domain.download.DebridStreamPrepareWorker
import com.forgeandfable.domain.model.ContentSource
import com.forgeandfable.domain.model.RealDebridSourceIdentity
import com.forgeandfable.domain.player.CachedDebridStreamPolicy
import com.forgeandfable.domain.player.DebridCacheAvailability
import com.forgeandfable.domain.player.DebridCacheHints
import com.forgeandfable.domain.player.DebridCacheProvider
import com.forgeandfable.domain.player.DebridCacheState
import com.forgeandfable.domain.player.DebridStreamPollResult
import com.forgeandfable.domain.player.DebridStreamPreparation
import com.forgeandfable.domain.player.DebridStreamPreparePolicy
import com.forgeandfable.domain.player.DebridStreamPreparer
import com.forgeandfable.domain.player.displayName
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Prepares a debrid-backed stream on the book detail screen: resolving which
 * provider can serve a magnet, submitting it when needed, waiting briefly in the
 * foreground, and handing any longer wait to [DebridStreamPrepareWorker].
 *
 * Every exit is a typed [DebridStreamPreparation] rather than a bare null. The
 * ten separate null returns this replaced all reached the user as the same
 * "still preparing, tap Stream again" advice, including the cases where the
 * provider had reported outright failure and retrying could not possibly work.
 */
internal class BookDetailDebridStreamCoordinator(
    private val uiState: MutableStateFlow<BookDetailUiState>,
    private val libraryRepository: LibraryRepository,
    private val audibleRepository: AudibleRepository,
    private val torBoxRepository: TorBoxRepository,
    private val realDebridRepository: RealDebridRepository,
    private val tokenProvider: TokenProvider,
    private val streamPreparer: DebridStreamPreparer,
    private val appContext: Context,
) {
    /**
     * Stream must not leave/keep READY, or detail auto-resume and the download
     * worker will treat the title as a pending device download.
     */
    suspend fun clearReadyStatusForStream(item: LibraryItemEntity): LibraryItemEntity {
        val cleared = itemClearedForStream(item) ?: return item
        if (item.id > 0L) {
            libraryRepository.update(cleared)
            WorkManager.getInstance(appContext)
                .cancelUniqueWork(DebridDownloadRetryWorker.workName(item.id))
        }
        markMatchingSource(uiState, cleared)
        uiState.update { it.copy(
            item = it.item?.mergeDownloadState(cleared),
        ) }
        return cleared
    }

    suspend fun prepareMagnetForDebridStream(source: LibraryItemEntity): DebridStreamPreparation {
        if (!DownloadSourcePolicy.isMagnetUrl(source.remoteUrl)) {
            return DebridStreamPreparation.NotStreamable
        }
        val state = uiState.value

        // Rejoin a preparation already in flight rather than submitting the same
        // magnet again. The provider kept caching while the user was away, so
        // re-submitting would restart a wait that is already part-served.
        resumablePreparation(source)?.let { resumed ->
            uiState.update { it.copy(streamPrepareItemId = resumed.item.id) }
            // Re-arm the worker: the previous one may have finished its run, hit
            // its retry ceiling, or been cleared with the app's work database.
            // Without this, rejoining would silently drop back to a foreground-
            // only wait, which is the behaviour this whole path replaces.
            DebridStreamPrepareWorker.enqueue(appContext, resumed.item.id)
            return pollUntilReadyOrBackground(
                item = resumed.item,
                provider = resumed.provider,
                torrentId = resumed.torrentId,
                startedAt = resumed.startedAt,
            )
        }

        val hash = TorBoxRepository.extractInfoHash(source.remoteUrl.orEmpty())
        val liveTorBoxCached = if (state.torBoxEnabled && !hash.isNullOrBlank()) {
            torBoxRepository.checkCached(hash).getOrNull()
        } else {
            null
        }
        val provider = CachedDebridStreamPolicy.resolveProvider(
            source = source,
            torBoxEnabled = state.torBoxEnabled,
            realDebridEnabled = state.realDebridEnabled,
            torBoxLiveCached = liveTorBoxCached,
        ) ?: return DebridStreamPreparation.NotConfigured

        val knownCached = DebridCacheAvailability
            .of(mapOf(source.remoteUrl.orEmpty() to DebridCacheHints(torBox = liveTorBoxCached)))
            .stateFor(source, state.torBoxEnabled, state.realDebridEnabled) == DebridCacheState.CACHED

        uiState.update { it.copy(
            sourceActionMessage = if (knownCached) {
                "Preparing ${provider.displayName} cached stream…"
            } else {
                "Adding to ${provider.displayName} for streaming…"
            },
            sourceActionError = null,
        ) }

        return when (provider) {
            DebridCacheProvider.TORBOX -> submitAndPrepareTorBox(source)
            DebridCacheProvider.REAL_DEBRID -> submitAndPrepareRealDebrid(source)
        }
    }

    /**
     * Ends an in-flight preparation the user backed out of: clears the markers,
     * cancels the worker, and drops a row that only ever existed to hold the
     * preparation.
     */
    suspend fun cancelPreparation() {
        // Targets the row the preparation wrote, which is usually a source
        // candidate rather than the book on screen.
        val itemId = uiState.value.streamPrepareItemId
        if (itemId != null && itemId > 0L) {
            DebridStreamPrepareWorker.cancel(appContext, itemId)
            libraryRepository.getById(itemId)?.let { stored ->
                discardOrKeep(
                    stored.copy(
                        streamPrepareTorrentId = null,
                        streamPrepareProvider = null,
                        streamPrepareStartedAt = null,
                    ),
                )
            }
        }
        uiState.update { it.copy(
            sourceActionMessage = null,
            streamPrepareStartedAt = null,
            streamPrepareItemId = null,
            streamPrepareInsertedItemId = null,
        ) }
    }

    private suspend fun resumablePreparation(source: LibraryItemEntity): ResumedPreparation? {
        val stored = when {
            source.id > 0L -> libraryRepository.getById(source.id)
            else -> libraryRepository.findBySource(source.source.name, source.sourceId)
        } ?: return null
        val torrentId = stored.streamPrepareTorrentId ?: return null
        if (
            !DebridStreamPreparePolicy.hasLivePreparation(
                streamPrepareTorrentId = torrentId,
                streamPrepareStartedAt = stored.streamPrepareStartedAt,
                now = System.currentTimeMillis(),
            )
        ) {
            return null
        }
        val provider = stored.streamPrepareProvider
            ?.let { name -> DebridCacheProvider.entries.firstOrNull { it.name == name } }
            ?: return null
        return ResumedPreparation(
            item = stored,
            provider = provider,
            torrentId = torrentId,
            startedAt = stored.streamPrepareStartedAt ?: System.currentTimeMillis(),
        )
    }

    private suspend fun submitAndPrepareTorBox(source: LibraryItemEntity): DebridStreamPreparation {
        val remote = source.remoteUrl.orEmpty()
        if (tokenProvider.getToken().isNullOrBlank()) return DebridStreamPreparation.NotConfigured

        val prepared = prepareLibraryItem(uiState, libraryRepository, audibleRepository, source, remote)
        val submission = torBoxRepository.submitTorrent(remote)
        val createResult = submission.getOrNull()
            ?: return DebridStreamPreparation.SubmissionFailed(
                providerActionError(submission.exceptionOrNull(), "Failed to queue torrent on TorBox"),
            )
        val torrentId = createResult.torrentId
            ?: return DebridStreamPreparation.SubmissionFailed(
                "TorBox accepted the magnet but returned no torrent id. Try another version.",
            )

        val startedAt = System.currentTimeMillis()
        val registered = registerPreparation(
            prepared.copy(
                source = ContentSource.TORBOX,
                sourceId = TorBoxSourceType.TORRENT.sourceId(torrentId),
                torBoxTorrentId = torrentId,
            ),
            provider = DebridCacheProvider.TORBOX,
            torrentId = torrentId.toString(),
            startedAt = startedAt,
        )
        return pollUntilReadyOrBackground(
            item = registered,
            provider = DebridCacheProvider.TORBOX,
            torrentId = torrentId.toString(),
            startedAt = startedAt,
        )
    }

    private suspend fun submitAndPrepareRealDebrid(source: LibraryItemEntity): DebridStreamPreparation {
        val remote = source.remoteUrl.orEmpty()
        if (tokenProvider.getToken(DebridProviderKey.REAL_DEBRID).isNullOrBlank()) {
            return DebridStreamPreparation.NotConfigured
        }

        val prepared = prepareRealDebridLibraryItem(uiState, libraryRepository, audibleRepository, source, remote)
        val submission = realDebridRepository.addMagnet(remote)
        val createResult = submission.getOrNull()
            ?: return DebridStreamPreparation.SubmissionFailed(
                providerActionError(submission.exceptionOrNull(), "Failed to add magnet to Real-Debrid"),
            )

        val startedAt = System.currentTimeMillis()
        val registered = registerPreparation(
            prepared.copy(
                source = ContentSource.REAL_DEBRID,
                sourceId = RealDebridSourceIdentity.torrentSourceId(createResult.torrentId),
                realDebridTorrentId = createResult.torrentId,
            ),
            provider = DebridCacheProvider.REAL_DEBRID,
            torrentId = createResult.torrentId,
            startedAt = startedAt,
        )
        return pollUntilReadyOrBackground(
            item = registered,
            provider = DebridCacheProvider.REAL_DEBRID,
            torrentId = createResult.torrentId,
            startedAt = startedAt,
        )
    }

    /**
     * Persists the in-flight preparation and hands it to the background worker
     * straight away, before any foreground polling.
     *
     * The row is written *now*, not once files are ready. That reverses the
     * previous rule, which kept the torrent in memory so a cancelled preparation
     * left no library row — but which also meant walking away from the screen
     * discarded a torrent the provider was still caching. Cancellation is
     * handled explicitly instead, by [cancelPreparation].
     *
     * `downloadStatus` stays NONE throughout, so none of this reads as a pending
     * device download.
     */
    private suspend fun registerPreparation(
        item: LibraryItemEntity,
        provider: DebridCacheProvider,
        torrentId: String,
        startedAt: Long,
    ): LibraryItemEntity {
        val pending = item.copy(
            downloadStatus = DebridStreamPreparePolicy.persistedDownloadStatus,
            downloadError = null,
            streamPrepareTorrentId = torrentId,
            streamPrepareProvider = provider.name,
            streamPrepareStartedAt = startedAt,
        )
        // Whether the row already existed decides, later, if abandoning this
        // preparation may delete it. A row the user saved themselves is never
        // ours to remove; see BookDetailStreamPreparePersistence.
        val existed = libraryRepository.findBySource(pending.source.name, pending.sourceId) != null
        val id = upsertLibraryItem(libraryRepository, pending)
        val persisted = pending.copy(id = id)
        markMatchingSource(uiState, persisted)
        uiState.update { it.copy(
            streamPrepareStartedAt = startedAt,
            streamPrepareItemId = id,
            streamPrepareInsertedItemId = id.takeIf { !existed },
        ) }
        DebridStreamPrepareWorker.enqueue(appContext, id)
        return persisted
    }

    /**
     * Polls in the foreground for a short window, then leaves it to the worker.
     *
     * The window is deliberately about a minute rather than the five it used to
     * be. Blocking the screen longer buys nothing now that the wait continues in
     * the background: a cached torrent resolves well inside a minute, and an
     * uncached one will not resolve inside five either.
     */
    private suspend fun pollUntilReadyOrBackground(
        item: LibraryItemEntity,
        provider: DebridCacheProvider,
        torrentId: String,
        startedAt: Long,
    ): DebridStreamPreparation {
        uiState.update { it.copy(streamPrepareStartedAt = startedAt) }
        repeat(FOREGROUND_POLL_ATTEMPTS) { attempt ->
            when (val result = streamPreparer.pollOnce(item, provider, torrentId)) {
                is DebridStreamPollResult.Ready -> {
                    markMatchingSource(uiState, result.item)
                    uiState.update { it.copy(
                        streamPrepareStartedAt = null,
                        streamPrepareItemId = null,
                        streamPrepareInsertedItemId = null,
                    ) }
                    return DebridStreamPreparation.Ready(result.item)
                }
                is DebridStreamPollResult.Failed -> {
                    endPreparation(item.id)
                    return DebridStreamPreparation.ProviderFailed(result.reason)
                }
                is DebridStreamPollResult.NoPlayableFiles -> {
                    endPreparation(item.id)
                    return DebridStreamPreparation.NoPlayableFiles(result.detail)
                }
                is DebridStreamPollResult.NeedsFileChoice ->
                    return DebridStreamPreparation.NeedsFileChoice(
                        item = item,
                        torrentId = result.torrentId,
                        provider = provider,
                    )
                is DebridStreamPollResult.Waiting -> uiState.update { state ->
                    state.copy(
                        sourceActionMessage = result.status
                            ?: "${provider.displayName} is preparing this torrent…",
                    )
                }
                DebridStreamPollResult.NotVisibleYet -> uiState.update { state ->
                    state.copy(
                        sourceActionMessage = "Waiting for ${provider.displayName} to accept the torrent…",
                    )
                }
            }
            if (attempt < FOREGROUND_POLL_ATTEMPTS - 1) delay(FOREGROUND_POLL_DELAY_MS)
        }
        return DebridStreamPreparation.PreparingInBackground(
            item = item,
            provider = provider,
            startedAt = startedAt,
        )
    }

    /** Clears the markers and stops the worker once an outcome is known. */
    private suspend fun endPreparation(itemId: Long) {
        if (itemId > 0L) {
            DebridStreamPrepareWorker.cancel(appContext, itemId)
            libraryRepository.getById(itemId)?.let { stored ->
                discardOrKeep(
                    stored.copy(
                        streamPrepareTorrentId = null,
                        streamPrepareProvider = null,
                        streamPrepareStartedAt = null,
                    ),
                )
            }
        }
        uiState.update { it.copy(
            streamPrepareStartedAt = null,
            streamPrepareItemId = null,
            streamPrepareInsertedItemId = null,
        ) }
    }

    /**
     * Deletes a row this preparation inserted and that still holds nothing else,
     * otherwise writes the cleared markers back.
     */
    private suspend fun discardOrKeep(cleared: LibraryItemEntity) {
        val insertedByPreparation = uiState.value.streamPrepareInsertedItemId == cleared.id
        if (
            BookDetailStreamPreparePersistence.shouldDeleteOnAbandon(
                item = cleared,
                insertedByPreparation = insertedByPreparation,
            )
        ) {
            libraryRepository.delete(cleared.id)
        } else {
            libraryRepository.update(cleared)
        }
    }

    private data class ResumedPreparation(
        val item: LibraryItemEntity,
        val provider: DebridCacheProvider,
        val torrentId: String,
        val startedAt: Long,
    )

    private companion object {
        const val FOREGROUND_POLL_ATTEMPTS = 12
        const val FOREGROUND_POLL_DELAY_MS = 5_000L
    }
}
