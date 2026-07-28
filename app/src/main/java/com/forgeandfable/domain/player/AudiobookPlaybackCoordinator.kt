package com.forgeandfable.domain.player

import com.forgeandfable.data.local.dao.UserSettingsDao
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.local.entity.ProgressEntity
import com.forgeandfable.data.local.entity.UserSettingsEntity
import com.forgeandfable.data.repository.DebridAudioParts
import com.forgeandfable.data.repository.LibraryRepository
import java.io.File

sealed interface AudiobookPlaybackResult {
    data object Started : AudiobookPlaybackResult
    data class DownloadRequired(val source: LibraryItemEntity) : AudiobookPlaybackResult
    data class Failed(val reason: AudiobookStreamResult) : AudiobookPlaybackResult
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
)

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
            )
        },
        localPathExists = { File(it).isFile },
        refreshHandlerAttacher = playerManager::setStreamRefreshHandler,
    )

    fun initialize() {
        refreshHandlerAttacher { descriptor -> streamResolver.refresh(descriptor) }
    }

    suspend fun playDefault(
        item: LibraryItemEntity,
        rankedCandidates: List<LibraryItemEntity> = emptyList(),
        chapterTitles: List<PlayerChapter> = emptyList(),
    ): AudiobookPlaybackResult {
        val preference = AudiobookDeliveryPreferenceResolver.resolve(
            global = AudiobookDeliveryPreference.fromStorage(settingsReader()?.audiobookDeliveryPreference),
            override = item.audiobookDeliveryOverride?.let { stored ->
                AudiobookDeliveryPreference.entries.firstOrNull { it.storageValue == stored }
            },
        )
        return when (preference) {
            AudiobookDeliveryPreference.DOWNLOAD_FIRST -> playDownloadFirst(item, chapterTitles)
            AudiobookDeliveryPreference.STREAM_FIRST -> playStreamFirst(
                playbackItem = item,
                candidates = rankedCandidates.ifEmpty { listOf(item) },
                chapterTitles = chapterTitles,
            )
        }
    }

    suspend fun playExact(
        source: LibraryItemEntity,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ): AudiobookPlaybackResult =
        playResolved(playbackItem = source, source = source, chapterTitles = chapterTitles)

    private suspend fun playDownloadFirst(
        item: LibraryItemEntity,
        chapterTitles: List<PlayerChapter>,
    ): AudiobookPlaybackResult {
        val local = localMedia(item) ?: return AudiobookPlaybackResult.DownloadRequired(item)
        startPlayback(item, local.urls, local.partDurationsMs, chapterTitles = chapterTitles)
        return AudiobookPlaybackResult.Started
    }

    private suspend fun playStreamFirst(
        playbackItem: LibraryItemEntity,
        candidates: List<LibraryItemEntity>,
        chapterTitles: List<PlayerChapter>,
    ): AudiobookPlaybackResult {
        candidates.forEach { candidate ->
            when (val resolved = streamResolver.resolve(candidate)) {
                is AudiobookStreamResult.Playable -> {
                    startPlayback(
                        playbackItem,
                        resolved.urls,
                        resolved.partDurationsMs,
                        resolved.refreshDescriptor,
                        chapterTitles,
                    )
                    return AudiobookPlaybackResult.Started
                }
                AudiobookStreamResult.UnsupportedSource,
                AudiobookStreamResult.NoPlayableAudio,
                -> Unit
                is AudiobookStreamResult.ProviderUnavailable,
                is AudiobookStreamResult.ResolutionFailed,
                -> return AudiobookPlaybackResult.Failed(resolved)
            }
        }

        localMedia(playbackItem)?.let { local ->
            startPlayback(playbackItem, local.urls, local.partDurationsMs, chapterTitles = chapterTitles)
            return AudiobookPlaybackResult.Started
        }
        return AudiobookPlaybackResult.Failed(AudiobookStreamResult.NoPlayableAudio)
    }

    private suspend fun playResolved(
        playbackItem: LibraryItemEntity,
        source: LibraryItemEntity,
        chapterTitles: List<PlayerChapter>,
    ): AudiobookPlaybackResult = when (val resolved = streamResolver.resolve(source)) {
        is AudiobookStreamResult.Playable -> {
            startPlayback(
                playbackItem,
                resolved.urls,
                resolved.partDurationsMs,
                resolved.refreshDescriptor,
                chapterTitles,
            )
            AudiobookPlaybackResult.Started
        }
        else -> AudiobookPlaybackResult.Failed(resolved)
    }

    private suspend fun startPlayback(
        item: LibraryItemEntity,
        urls: List<String>,
        partDurationsMs: List<Long>,
        refreshDescriptor: StreamRefreshDescriptor? = null,
        chapterTitles: List<PlayerChapter> = emptyList(),
    ) {
        playbackStarter(
            PlaybackCall(
                urls = urls,
                title = item.title,
                author = item.author,
                coverUrl = item.coverUrl,
                seekToMs = progressReader(item.id)?.positionMs?.coerceAtLeast(0L) ?: 0L,
                libraryItemId = item.id,
                chapterTitles = chapterTitles,
                partDurationsMs = partDurationsMs,
                refreshDescriptor = refreshDescriptor,
            ),
        )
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
}
