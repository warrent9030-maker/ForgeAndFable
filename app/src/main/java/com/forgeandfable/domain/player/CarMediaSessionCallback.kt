package com.forgeandfable.domain.player

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.forgeandfable.data.repository.LibraryRepository
import com.forgeandfable.domain.model.MediaType
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import javax.inject.Inject

/**
 * Maximum time to wait for database queries in Android Auto callbacks.
 * Prevents indefinite blocking of Binder threads.
 */
private const val AUTO_CALLBACK_TIMEOUT_MS = 5_000L

/**
 * Media browse callback for Android Auto / Android Automotive OS.
 *
 * Exposes the library as a flat list of audiobooks under [ROOT_ID].
 * Android Auto will show these in the "Browse" tab of the media browser.
 */
class CarMediaSessionCallback @Inject constructor(
    private val libraryRepository: LibraryRepository,
) : MediaLibraryService.MediaLibrarySession.Callback {

    companion object {
        const val ROOT_ID = "__ROOT__"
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

        return try {
            val items = runBlocking {
                withTimeout(AUTO_CALLBACK_TIMEOUT_MS) {
                    libraryRepository.observeAll().first().map { withProgress ->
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
                }
            }
            Futures.immediateFuture(
                LibraryResult.ofItemList(ImmutableList.copyOf(items), params),
            )
        } catch (e: Exception) {
            Futures.immediateFuture(
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
            )
        }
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

        return try {
            val entity = runBlocking {
                withTimeout(AUTO_CALLBACK_TIMEOUT_MS) { libraryRepository.getById(id) }
            }
                ?: return Futures.immediateFuture(
                    LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
                )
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
            Futures.immediateFuture(LibraryResult.ofItem(mediaItem, null))
        } catch (e: Exception) {
            Futures.immediateFuture(
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE),
            )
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
                .setArtworkUri(coverUrl?.let { Uri.parse(it) })
                .setMediaType(mediaType)
                .build(),
        )
        .build()
}
