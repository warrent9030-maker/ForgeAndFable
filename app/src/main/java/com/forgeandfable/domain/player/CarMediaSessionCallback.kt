package com.forgeandfable.domain.player

import android.content.Context
import androidx.core.net.toUri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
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
                val items = libraryRepository.observeAll().first().map { withProgress ->
                    val item = withProgress.item
                    buildMediaItem(
                        mediaId = item.id.toString(),
                        title = item.title,
                        artist = item.author,
                        coverUrl = item.coverUrl,
                        mediaType = if (item.mediaType == MediaType.AUDIOBOOK)
                            MediaMetadata.MEDIA_TYPE_AUDIO_BOOK
                        else
                            MediaMetadata.MEDIA_TYPE_MUSIC,
                    )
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
                val mediaItem = buildMediaItem(
                    mediaId = entity.id.toString(),
                    title = entity.title,
                    artist = entity.author,
                    coverUrl = entity.coverUrl,
                    mediaType = if (entity.mediaType == MediaType.AUDIOBOOK)
                        MediaMetadata.MEDIA_TYPE_AUDIO_BOOK
                    else
                        MediaMetadata.MEDIA_TYPE_MUSIC,
                )
                LibraryResult.ofItem(mediaItem, null)
            } catch (e: Exception) {
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            }
        }.asListenableFuture()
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
