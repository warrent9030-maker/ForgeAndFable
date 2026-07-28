package com.forgeandfable.domain.player

import android.content.Context
import androidx.core.net.toUri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.C
import com.forgeandfable.data.local.entity.LibraryItemEntity
import androidx.media3.common.util.UnstableApi
import com.forgeandfable.domain.player.AudiobookPreparationResult
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.MediaType
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.asListenableFuture
import kotlinx.coroutines.async
import javax.inject.Inject

/**
 * Media browse callback for Android Auto / Android Automotive OS.
 *
 * Exposes the library as a flat list of audiobooks under [ROOT_ID].
 * Android Auto will show these in the "Browse" tab of the media browser.
 */
class CarMediaSessionCallback @Inject constructor(
    @ApplicationContext private val context: Context,
    private val libraryRepository: LibraryRepository,
    private val playerManager: ForgePlayerManager,
    private val audiobookPlaybackCoordinator: AudiobookPlaybackCoordinator,
) : MediaLibraryService.MediaLibrarySession.Callback {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    companion object {
        const val ROOT_ID = "__ROOT__"
    }

    fun cancel() {
        scope.cancel()
    }

    @OptIn(UnstableApi::class)
    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): MediaSession.ConnectionResult {
        val isOwnApp = controller.packageName == context.packageName
        if (!isOwnApp && !controller.isTrusted) {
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
            return Futures.immediateFuture(
                LibraryResult.ofItemList(ImmutableList.of(), params),
            )
        }

        return scope.async(Dispatchers.IO) {
            try {
                val items = libraryRepository.observeAll().first()
                    .filter { it.item.mediaType == MediaType.AUDIOBOOK }
                    .mapNotNull { withProgress ->
                    val item = withProgress.item
                    buildBrowseMediaItem(item)
                }
                LibraryResult.ofItemList(ImmutableList.copyOf(items), params)
            } catch (e: Exception) {
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            }
        }.asListenableFuture()
    }

    override fun onGetItem(
        session: MediaLibraryService.MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        val id = mediaId.toLongOrNull()
            ?: return Futures.immediateFuture(
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
            )

        return scope.async(Dispatchers.IO) {
            try {
                val entity = libraryRepository.getById(id)
                    ?: return@async LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                if (entity.mediaType != MediaType.AUDIOBOOK) {
                    return@async LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                }
                val mediaItem = buildBrowseMediaItem(entity) ?: return@async LibraryResult.ofError<MediaItem>(LibraryResult.RESULT_ERROR_BAD_VALUE)
                LibraryResult.ofItem(mediaItem, null)
            } catch (e: Exception) {
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            }
        }.asListenableFuture()
    }

    @OptIn(UnstableApi::class)
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.async(Dispatchers.IO) {
        val requested = mediaItems.getOrNull(startIndex.coerceAtLeast(0)) ?: mediaItems.firstOrNull()
        val id = requested?.mediaId?.let(AutoPlaybackResolver::libraryItemId)
        val item = id?.let { libraryRepository.getById(it) }
            ?.takeIf { it.mediaType == MediaType.AUDIOBOOK }
        if (item == null) {
            MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)
        } else {
                val persisted = libraryRepository.getProgress(item.id)?.positionMs ?: startPositionMs
                val preparation = audiobookPlaybackCoordinator.prepareDefault(item)
                val resolved = when (preparation) {
                    is AudiobookPreparationResult.Ready -> buildPlayableMediaItems(item, preparation.preparation.urls)
                    else -> emptyList()
                }
                val selection = when (preparation) {
                    is AudiobookPreparationResult.Ready -> AutoPlaybackResolver.resolve(
                        preparation.preparation.urls,
                        preparation.preparation.partDurationsMs,
                        persisted,
                    )
                    else -> null
                }

            MediaSession.MediaItemsWithStartPosition(
                resolved,
                selection?.startIndex ?: 0,
                selection?.startPositionMs ?: 0L,
            )
        }
    }.asListenableFuture()

    override fun onAddMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
    ): ListenableFuture<List<MediaItem>> = scope.async(Dispatchers.IO) {
        mediaItems.flatMap { requested ->
            val id = AutoPlaybackResolver.libraryItemId(requested.mediaId) ?: return@flatMap emptyList()
            val item = libraryRepository.getById(id)
                ?.takeIf { it.mediaType == MediaType.AUDIOBOOK }
                ?: return@flatMap emptyList()
            val preparation = audiobookPlaybackCoordinator.prepareDefault(item)
            when (preparation) {
                is AudiobookPreparationResult.Ready -> buildPlayableMediaItems(item, preparation.preparation.urls)
                else -> emptyList()
            }
        }
    }.asListenableFuture()

    private fun buildBrowseMediaItem(item: LibraryItemEntity): MediaItem {
        return CarBrowseMediaPolicy.build(item)
    }

    private fun buildPlayableMediaItems(item: LibraryItemEntity, urls: List<String>): List<MediaItem> {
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
                        .setIsPlayable(true)
                        .build(),
                )
                .build()
        }
    }

    private fun buildMediaItem(
        mediaId: String,
        title: String,
        artist: String,
        coverUrl: String?,
        mediaType: Int,
    ): MediaItem = MediaItem.Builder()
        .setMediaId(mediaId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist)
                .setArtworkUri(coverUrl?.toUri())
                .setMediaType(mediaType)
                .build(),
        )
        .build()
}

internal object CarBrowseMediaPolicy {
    fun build(item: LibraryItemEntity): MediaItem {
        val localUri = com.forgeandfable.data.repository.DebridAudioParts.decodeLocalPaths(item.localPartPaths).firstOrNull()
            ?: com.forgeandfable.data.repository.DebridAudioParts.decode(item.torBoxAudioParts).firstNotNullOfOrNull { it.localPath }
            ?: item.localFilePath
        val builder = MediaItem.Builder()
            .setMediaId(item.id.toString())
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(item.title)
                    .setArtist(item.author)
                    .setArtworkUri(item.coverUrl?.toUri())
                    .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK)
                    .setIsPlayable(true)
                    .build(),
            )
        if (!localUri.isNullOrBlank()) {
            val uri = if (localUri.startsWith("/")) android.net.Uri.fromFile(java.io.File(localUri)) else localUri.toUri()
            builder.setUri(uri)
        }
        return builder.build()
    }
}
