package com.forgeandfable.domain.player

import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.LibraryRepository
import java.io.File
import kotlin.math.roundToLong

sealed interface AudiobookPlaybackResult {
    data object Started : AudiobookPlaybackResult
    data class DownloadRequired(val source: LibraryItemEntity) : AudiobookPlaybackResult
    /**
     * [retryable] is false where tapping Stream again cannot possibly work — a
     * torrent the provider has declared failed, a release with no playable
     * audio, or a preparation already continuing in the background. Offering a
     * Retry button in those cases was the core of the old behaviour, where every
     * distinct failure collapsed into "tap Stream again in a moment".
     */
    data class Failed(
        val reason: AudiobookStreamResult,
        val retryable: Boolean = true,
    ) : AudiobookPlaybackResult
}

internal data class PlaybackCall(
    val urls: List<String>,
    val title: String,
    val author: String,
    val coverUrl: String?,
    val seekToMs: Long,
    val libraryItemId: Long,
    val chapterTitles: List<PlayerChapter>,
    val partDurationsMs: List<Long>,
    val refreshDescriptor: StreamRefreshDescriptor? = null,
    val seekToFraction: Double? = null,
)

data class AudiobookPlaybackPreparation(
    val source: LibraryItemEntity,
    val urls: List<String>,
    val partDurationsMs: List<Long>,
    val refreshDescriptor: StreamRefreshDescriptor? = null,
)

sealed interface AudiobookPreparationResult {
    data class Ready(val preparation: AudiobookPlaybackPreparation) : AudiobookPreparationResult
    data class DownloadRequired(val source: LibraryItemEntity) : AudiobookPreparationResult
    data class Failed(val reason: AudiobookStreamResult) : AudiobookPreparationResult
}

class AudiobookPlaybackCoordinator internal constructor(
    private val streamResolver: AudiobookStreamResolver,
    private val settingsReader: suspend () -> UserSettingsEntity?,
    private val progressReader: suspend (Long) -> ProgressEntity?,
    private val playbackStarter: suspend (PlaybackCall) -> Unit,
    private val localPathExists: (String) -> Boolean,
    private val refreshHandlerAttacher: ((suspend (StreamRefreshDescriptor) -> AudiobookStreamResult) -> Unit) = {},
) {
    constructor(
        streamResolver: AudiobookStreamResolver,
        userSettingsDao: UserSettingsDao,
        libraryRepository: LibraryRepository,
        playerManager: ForgePlayerManager,
    ) : this(
        streamResolver = streamResolver,
        settingsReader = userSettingsDao::get,
        progressReader = libraryRepository::getProgress,
        playbackStarter = { call ->
            playerManager.loadAndPlay(
                urls = call.urls,
                title = call.title,
                author = call.author,
                coverUrl = call.coverUrl,
                seekToMs = call.seekToMs,
                libraryItemId = call.libraryItemId,
                chapterTitles = call.chapterTitles,
                partDurationsMs = call.partDurationsMs,
                refreshDescriptor = call.refreshDescriptor,
                seekToFraction = call.seekToFraction,
            )
        },
        localPathExists = { File(it).isFile },
        refreshHandlerAttacher = playerManager::setStreamRefreshHandler,
    )

    fun initialize() {
        refreshHandlerAttacher { descriptor -> streamResolver.refresh(descriptor) }
    }

    suspend fun prepareDefault(
        item: LibraryItemEntity,
        rankedCandidates: List<LibraryItemEntity> = emptyList(),
    ): AudiobookPreparationResult {
        val preference = AudiobookDeliveryPreferenceResolver.resolve(
            global = AudiobookDeliveryPreference.fromStorage(settingsReader()?.audiobookDeliveryPreference),
            override = item.audiobookDeliveryOverride?.let { stored ->
                AudiobookDeliveryPreference.entries.firstOrNull { it.storageValue == stored }
            },
        )
        return when (preference) {
            AudiobookDeliveryPreference.DOWNLOAD_FIRST -> localMedia(item)?.let {
                AudiobookPreparationResult.Ready(AudiobookPlaybackPreparation(item, it.urls, it.partDurationsMs))
            } ?: AudiobookPreparationResult.DownloadRequired(item)
            AudiobookDeliveryPreference.STREAM_FIRST -> {
                // A complete downloaded copy always wins: streaming a book that is
                // already on the device spends data and fails offline for nothing.
                // Stream first decides what happens when there is no such copy.
                localMedia(item)?.let {
                    return AudiobookPreparationResult.Ready(
                        AudiobookPlaybackPreparation(item, it.urls, it.partDurationsMs),
                    )
                }
                var actionableFailure: AudiobookStreamResult? = null
                val candidatesToTry = rankedCandidates.ifEmpty {
                    listOf(item).filterNot(::isMagnetOnlyCandidate)
                }
                candidatesToTry.forEach { candidate ->
                    when (val resolved = streamResolver.resolve(candidate)) {
                        is AudiobookStreamResult.Playable -> return AudiobookPreparationResult.Ready(
                            AudiobookPlaybackPreparation(item, resolved.urls, resolved.partDurationsMs, resolved.refreshDescriptor),
                        )
                        AudiobookStreamResult.UnsupportedSource,
                        AudiobookStreamResult.NoPlayableAudio -> Unit
                        is AudiobookStreamResult.ProviderUnavailable,
                        is AudiobookStreamResult.ResolutionFailed -> actionableFailure = resolved
                    }
                }
                AudiobookPreparationResult.Failed(actionableFailure ?: AudiobookStreamResult.NoPlayableAudio)
            }
        }
    }

    suspend fun prepareExact(source: LibraryItemEntity): AudiobookPreparationResult =
        when (val resolved = streamResolver.resolve(source)) {
            is AudiobookStreamResult.Playable -> AudiobookPreparationResult.Ready(
                AudiobookPlaybackPreparation(source, resolved.urls, resolved.partDurationsMs, resolved.refreshDescriptor),
            )
            else -> AudiobookPreparationResult.Failed(resolved)
        }

    private suspend fun startPrepared(
        preparation: AudiobookPlaybackPreparation,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) = startPlayback(
        preparation.source,
        preparation.urls,
        preparation.partDurationsMs,
        preparation.refreshDescriptor,
        chapterTitles,
    )

    suspend fun playDefault(
        item: LibraryItemEntity,
        rankedCandidates: List<LibraryItemEntity> = emptyList(),
        chapterTitles: List<PlayerChapter> = emptyList(),
    ): AudiobookPlaybackResult = when (val prepared = prepareDefault(item, rankedCandidates)) {
        is AudiobookPreparationResult.Ready -> {
            startPrepared(prepared.preparation, chapterTitles)
            AudiobookPlaybackResult.Started
        }
        is AudiobookPreparationResult.DownloadRequired -> AudiobookPlaybackResult.DownloadRequired(prepared.source)
        is AudiobookPreparationResult.Failed -> AudiobookPlaybackResult.Failed(prepared.reason)
    }

    suspend fun playExact(
        source: LibraryItemEntity,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ): AudiobookPlaybackResult = when (val prepared = prepareExact(source)) {
        is AudiobookPreparationResult.Ready -> {
            startPrepared(prepared.preparation, chapterTitles)
            AudiobookPlaybackResult.Started
        }
        is AudiobookPreparationResult.Failed -> AudiobookPlaybackResult.Failed(prepared.reason)
        is AudiobookPreparationResult.DownloadRequired -> AudiobookPlaybackResult.DownloadRequired(prepared.source)
    }

    private suspend fun startPlayback(
        item: LibraryItemEntity,
        urls: List<String>,
        partDurationsMs: List<Long>,
        refreshDescriptor: StreamRefreshDescriptor? = null,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) {
        // A finished book is parked at its very end. Resuming there would end
        // again at once, so playing it again starts from the beginning.
        val resume = progressReader(item.id)?.takeUnless { it.isCompleted }
        playbackStarter(
            PlaybackCall(
                urls = urls,
                title = item.title,
                author = item.author,
                coverUrl = item.coverUrl,
                seekToMs = resume?.let { startPositionMs(it, item, partDurationsMs) } ?: 0L,
                seekToFraction = resume?.takeIf { it.mirroredFromItemId != null }
                    ?.progress?.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0),
                libraryItemId = item.id,
                chapterTitles = chapterTitles,
                partDurationsMs = partDurationsMs,
                refreshDescriptor = refreshDescriptor,
            ),
        )
    }

    /**
     * Where to resume. A position mirrored from a linked edition is only
     * trustworthy as a fraction: its milliseconds were projected onto the
     * item's stored duration, which is often unknown for provider items and
     * then comes out as zero. Re-project it onto the best duration known here.
     */
    private fun startPositionMs(
        progress: ProgressEntity,
        item: LibraryItemEntity,
        partDurationsMs: List<Long>,
    ): Long {
        val stored = progress.positionMs.coerceAtLeast(0L)
        if (progress.mirroredFromItemId == null) return stored
        val totalMs = partDurationsMs.sum().takeIf { it > 0L }
            ?: item.durationMs.takeIf { it > 0L }
            ?: return stored
        return (progress.progress.coerceIn(0.0, 1.0) * totalMs).roundToLong().coerceIn(0L, totalMs)
    }

    private fun localMedia(item: LibraryItemEntity): AudiobookLocalMedia? {
        val explicitPaths = DebridAudioParts.decodeLocalPaths(item.localPartPaths)
        val explicitDurations = DebridAudioParts.decodeLocalDurations(item.localPartDurationsMs)
        localMultipart(explicitPaths, explicitDurations)?.let { return it }

        val providerParts = DebridAudioParts.decode(item.torBoxAudioParts)
        if (providerParts.isNotEmpty()) {
            if (providerParts.any { it.localPath.isNullOrBlank() }) return singleLocalMedia(item)
            val providerPaths = providerParts.map { it.localPath!! }
            val providerDurations = explicitDurations
                .takeIf { explicitPaths.isEmpty() || explicitPaths == providerPaths }
                .orEmpty()
            return localMultipart(providerPaths, providerDurations) ?: singleLocalMedia(item)
        }

        return singleLocalMedia(item)
    }

    private fun localMultipart(
        paths: List<String>,
        durationsMs: List<Long>,
    ): AudiobookLocalMedia? {
        if (paths.isEmpty() || paths.any { !localPathExists(it) }) return null
        if (durationsMs.isNotEmpty() && durationsMs.size != paths.size) return null
        return AudiobookLocalMedia(paths, durationsMs)
    }

    private fun singleLocalMedia(item: LibraryItemEntity): AudiobookLocalMedia? {
        val path = item.localFilePath?.takeIf { it.isNotBlank() && localPathExists(it) } ?: return null
        return AudiobookLocalMedia(listOf(path), emptyList())
    }

    /**
     * Magnet-only scraper hits are not directly streamable. Skip them as the empty-candidate
     * fallback so Play doesn't waste a resolve on a URL the stream resolver rejects.
     * Cache-aware Play prepares these through TorBox/Real-Debrid before streaming.
     */
    private fun isMagnetOnlyCandidate(item: LibraryItemEntity): Boolean {
        val url = item.remoteUrl?.trim().orEmpty()
        return url.startsWith("magnet:", ignoreCase = true)
    }
}
