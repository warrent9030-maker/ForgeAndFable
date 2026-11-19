package com.forgeandfable.domain.player

import androidx.media3.session.MediaConstants
import kotlinx.coroutines.withTimeoutOrNull
import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.forgeandfable.BuildConfig
import com.forgeandfable.data.local.entity.LibraryItemEntity
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.MediaType
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.asListenableFuture
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Media browse callback for Android Auto / Android Automotive OS, and the
 * session callback that resumes playback when the app isn't running.
 */
class CarMediaSessionCallback @Inject constructor(
    @ApplicationContext private val context: Context,
    libraryRepository: LibraryRepository,
    private val playerManager: ForgePlayerManager,
    audiobookPlaybackCoordinator: AudiobookPlaybackCoordinator,
    upNextPreferences: UpNextPreferences,
) : MediaLibraryService.MediaLibrarySession.Callback {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val controller = CarMediaRequestController(
        observeItems = { libraryRepository.observeAll().first().map { it.item } },
        getItem = libraryRepository::getById,
        // A finished book restarts from the beginning; see AudiobookPlaybackCoordinator.
        getProgressMs = { id ->
            libraryRepository.getProgress(id)?.let { if (it.isCompleted) 0L else it.positionMs }
        },
        prepare = audiobookPlaybackCoordinator::prepareDefault,
        startPlayback = { preparation, seekToMs, refreshDescriptor ->
            playerManager.loadAndPlay(
                urls = preparation.urls,
                title = preparation.source.title,
                author = preparation.source.author,
                coverUrl = preparation.source.coverUrl,
                seekToMs = seekToMs,
                libraryItemId = preparation.source.id,
                partDurationsMs = preparation.partDurationsMs,
                refreshDescriptor = preparation.refreshDescriptor,
            )
        },
    )

    private val resumption = PlaybackResumptionController(
        allProgress = libraryRepository::allProgress,
        getItem = libraryRepository::getById,
        getProgress = libraryRepository::getProgress,
        upNextPickId = { upNextPreferences.explicitNextId },
        clearPick = { upNextPreferences.explicitNextId = null },
        loadedItemId = { playerManager.playbackState.value.libraryItemId },
        prepare = { audiobookPlaybackCoordinator.prepareDefault(it) },
        load = { preparation, positionMs ->
            playerManager.loadAndPlay(
                urls = preparation.urls,
                title = preparation.source.title,
                author = preparation.source.author,
                coverUrl = preparation.source.coverUrl,
                seekToMs = positionMs,
                libraryItemId = preparation.source.id,
                partDurationsMs = preparation.partDurationsMs,
                playWhenReady = false,
                refreshDescriptor = preparation.refreshDescriptor,
            )
        },
    )

    companion object {
        const val ROOT_ID = "__ROOT__"

        /** A slow stream resolution must not hold the media button or the boot card for long. */
        private const val RESUMPTION_TIMEOUT_MS = 10_000L
    }

    fun cancel() = scope.cancel()

    @OptIn(UnstableApi::class)
    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        if (!CarMediaControllerPolicy.shouldAccept(
                controllerPackage = controller.packageName,
                appPackage = context.packageName,
                isTrusted = controller.isTrusted,
                allowDebugTestControllers = BuildConfig.DEBUG,
            )
        ) {
            return MediaSession.ConnectionResult.reject()
        }
        return super.onConnect(session, controller)
    }

    override fun onGetLibraryRoot(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> = Futures.immediateFuture(
        LibraryResult.ofItem(
            MediaItem.Builder()
                .setMediaId(ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle("Audiobooks")
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .build(),
                )
                .build(),
            params,
        ),
    )

    override fun onGetChildren(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
        if (parentId != ROOT_ID) {
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))
        }
        return scope.async(Dispatchers.IO) {
            runCatching { controller.getChildren() }.fold(
                onSuccess = {
                    LibraryResult.ofItemList(
                        ImmutableList.copyOf(CarBrowsePagingPolicy.page(it, page, pageSize)),
                        params,
                    )
                },
                onFailure = { LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE) },
            )
        }.asListenableFuture()
    }

    /**
     * Car hosts show a search affordance in the media browser. Without this the
     * search button is present but always returns nothing; voice
     * `MEDIA_PLAY_FROM_SEARCH` is handled separately via [CarVoiceSearchPolicy].
     */
    override fun onSearch(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> = scope.async {
        // notifySearchResultChanged must run on the session's application thread,
        // so only the library read is moved to IO.
        runCatching { withContext(Dispatchers.IO) { controller.search(query) } }.fold(
            onSuccess = { results ->
                session.notifySearchResultChanged(browser, query, results.size, params)
                LibraryResult.ofVoid()
            },
            onFailure = { LibraryResult.ofError<Void>(LibraryResult.RESULT_ERROR_BAD_VALUE) },
        )
    }.asListenableFuture()

    override fun onGetSearchResult(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: MediaLibraryService.LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = scope.async(Dispatchers.IO) {
        runCatching { controller.search(query) }.fold(
            onSuccess = {
                LibraryResult.ofItemList(
                    ImmutableList.copyOf(CarBrowsePagingPolicy.page(it, page, pageSize)),
                    params,
                )
            },
            onFailure = { LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE) },
        )
    }.asListenableFuture()

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val id = mediaId.toLongOrNull()
            ?: return Futures.immediateFuture(LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE))
        return scope.async(Dispatchers.IO) {
            runCatching { controller.getItem(id) }.fold(
                onSuccess = { item ->
                    item?.let { LibraryResult.ofItem(it, null) }
                        ?: LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
                },
                onFailure = { LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE) },
            )
        }.asListenableFuture()
    }

    /**
     * Play on headphones or the system media card while the app isn't running,
     * and the resume card Android builds at boot (idea-2026-10-29-2). Loads the
     * book to resume, paused, through the normal player path, then hands Media3
     * exactly what is on the player. A failed future means "nothing to resume":
     * Media3 then does nothing.
     */
    @OptIn(UnstableApi::class)
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.async {
        val target = withTimeoutOrNull(RESUMPTION_TIMEOUT_MS) { resumption.loadTarget() }
            ?: throw UnsupportedOperationException("Nothing to resume")
        val player = mediaSession.player
        check(player === playerManager.exoPlayer && player.mediaItemCount > 0) { "Nothing to resume" }
        val items = (0 until player.mediaItemCount).map { index ->
            ResumptionMediaItems.withCompletion(player.getMediaItemAt(index), target.progress)
        }
        MediaSession.MediaItemsWithStartPosition(items, player.currentMediaItemIndex, player.currentPosition)
    }.asListenableFuture()

    @OptIn(UnstableApi::class)
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.async(Dispatchers.IO) {
        val selection = controller.setMediaItems(mediaItems, startIndex, startPositionMs)
        MediaSession.MediaItemsWithStartPosition(
            selection.items,
            selection.startIndex,
            selection.startPositionMs,
        )
    }.asListenableFuture()

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controllerInfo: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = scope.async(Dispatchers.IO) {
        controller.addMediaItems(mediaItems)
    }.asListenableFuture()
}

internal data class CarPlaybackSelection(
    val items: List<MediaItem> = emptyList(),
    val startIndex: Int = 0,
    val startPositionMs: Long = 0L,
)

internal class CarMediaRequestController(
    private val observeItems: suspend () -> List<LibraryItemEntity>,
    private val getItem: suspend (Long) -> LibraryItemEntity?,
    private val getProgressMs: suspend (Long) -> Long?,
    private val prepare: suspend (LibraryItemEntity) -> AudiobookPreparationResult,
    private val startPlayback: (suspend (AudiobookPlaybackPreparation, Long, StreamRefreshDescriptor?) -> Unit)? = null,
) {
    suspend fun getChildren(): List<MediaItem> = observeItems()
        .filter { it.mediaType == MediaType.AUDIOBOOK }
        .map(CarBrowseMediaPolicy::build)

    suspend fun getItem(id: Long): MediaItem? = getItem.invoke(id)
        ?.takeIf { it.mediaType == MediaType.AUDIOBOOK }
        ?.let(CarBrowseMediaPolicy::build)

    suspend fun search(query: String): List<MediaItem> =
        CarSearchPolicy.search(query, observeItems()).map(CarBrowseMediaPolicy::build)

    suspend fun setMediaItems(
        requestedItems: List<MediaItem>,
        requestedIndex: Int,
        requestedPositionMs: Long,
    ): CarPlaybackSelection {
        val requested = requestedItems.getOrNull(requestedIndex.coerceAtLeast(0)) ?: requestedItems.firstOrNull()
        val item = resolveAudiobook(requested) ?: return CarPlaybackSelection()
        val preparation = prepare(item) as? AudiobookPreparationResult.Ready
            ?: return CarPlaybackSelection()
        val persisted = getProgressMs(item.id) ?: requestedPositionMs
        val playback = AutoPlaybackResolver.resolve(
            preparation.preparation.urls,
            preparation.preparation.partDurationsMs,
            persisted,
        ) ?: return CarPlaybackSelection()
        startPlayback?.invoke(
            preparation.preparation,
            playback.startPositionMs,
            preparation.preparation.refreshDescriptor,
        )
        return CarPlaybackSelection(
            items = CarPlayableMediaPolicy.build(item, preparation.preparation.urls),
            startIndex = playback.startIndex,
            startPositionMs = playback.startPositionMs,
        )
    }

    suspend fun addMediaItems(requestedItems: List<MediaItem>): List<MediaItem> = requestedItems.flatMap { requested ->
        val item = AutoPlaybackResolver.libraryItemId(requested.mediaId)
            ?.let { getItem.invoke(it) }
            ?.takeIf { it.mediaType == MediaType.AUDIOBOOK }
            ?: return@flatMap emptyList()
        val preparation = prepare(item) as? AudiobookPreparationResult.Ready
            ?: return@flatMap emptyList()
        CarPlayableMediaPolicy.build(item, preparation.preparation.urls)
    }

    private suspend fun resolveAudiobook(requested: MediaItem?): LibraryItemEntity? {
        val fromId = requested?.mediaId
            ?.let(AutoPlaybackResolver::libraryItemId)
            ?.let { getItem.invoke(it) }
            ?.takeIf { it.mediaType == MediaType.AUDIOBOOK }
        if (fromId != null) return fromId
        val query = requested?.requestMetadata?.searchQuery ?: return null
        return CarVoiceSearchPolicy.match(query, observeItems())
    }
}

/**
 * Car hosts browse in pages. Returning the full list for every page makes a
 * library repeat itself as the host pages through it, so honour the window the
 * host asked for.
 */
internal object CarBrowsePagingPolicy {
    fun <T> page(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0) return items
        // Long arithmetic: a host may pass Int.MAX_VALUE as pageSize to mean "all".
        val from = page.toLong() * pageSize.toLong()
        if (from >= items.size) return emptyList()
        val end = minOf(from + pageSize, items.size.toLong()).toInt()
        return items.subList(from.toInt(), end)
    }
}

/** Ranks library audiobooks for an in-car browse search. */
internal object CarSearchPolicy {
    fun search(query: String, items: List<LibraryItemEntity>): List<LibraryItemEntity> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()
        return items
            .filter { it.mediaType == MediaType.AUDIOBOOK }
            .mapNotNull { item -> rank(item, needle)?.let { item to it } }
            .sortedBy { it.second }
            .map { it.first }
    }

    private fun rank(item: LibraryItemEntity, needle: String): Int? = when {
        item.title.equals(needle, ignoreCase = true) -> 0
        item.title.contains(needle, ignoreCase = true) -> 1
        item.author.contains(needle, ignoreCase = true) -> 2
        else -> null
    }
}

internal object CarBrowseMediaPolicy {
    fun build(item: LibraryItemEntity): MediaItem = MediaItem.Builder()
        .setMediaId(item.id.toString())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(item.title)
                .setArtist(item.author)
                .setArtworkUri(item.coverUrl?.toUri())
                .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                // LibraryResult.verifyMediaItem rejects an item that does not set
                // both flags, which fails the entire browse request.
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .build(),
        )
        .build()
}

private object CarPlayableMediaPolicy {
    fun build(item: LibraryItemEntity, urls: List<String>): List<MediaItem> {
        val playable = PlaybackDescriptorRestorePolicy.playableUrls(urls) ?: return emptyList()
        return playable.mapIndexed { index, url ->
            val uri = if (url.startsWith("/")) android.net.Uri.fromFile(java.io.File(url)) else url.toUri()
            MediaItem.Builder()
                .setMediaId(AutoPlaybackResolver.partMediaId(item.id, index))
                .setUri(uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(item.title)
                        .setArtist(item.author)
                        .setAlbumTitle(if (playable.size > 1) "Part ${index + 1}" else null)
                        .setTrackNumber(index + 1)
                        .setTotalTrackCount(playable.size)
                        .setArtworkUri(item.coverUrl?.toUri())
                        .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                        .setIsBrowsable(false)
                        .setIsPlayable(true)
                        .build(),
                )
                .build()
        }
    }
}

/** The resume card shows how far through the book the user is. */
internal object ResumptionMediaItems {
    @OptIn(UnstableApi::class)
    fun withCompletion(item: MediaItem, progress: Double): MediaItem {
        val extras = android.os.Bundle(item.mediaMetadata.extras ?: android.os.Bundle.EMPTY).apply {
            putDouble(MediaConstants.EXTRAS_KEY_COMPLETION_PERCENTAGE, progress.coerceIn(0.0, 1.0))
            putInt(MediaConstants.EXTRAS_KEY_COMPLETION_STATUS, MediaConstants.EXTRAS_VALUE_COMPLETION_STATUS_PARTIALLY_PLAYED)
        }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }
}
